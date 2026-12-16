package com.dentalcheck.app

import java.io.*
import java.security.MessageDigest
import java.util.UUID

internal const val MODEL_PAIR = "YOLO11n FP16 60b6c84a · Auto 2cb1dfc4 · Teeth 68237ff6"
internal const val NUMBER_ORIGIN = "Автоматически по маске FDI"

internal data class SavedFrame(
    val angle:Angle, val timestamp:Long, val source:String, val mode:String, val threshold:Float,
    val maximum:Float, val probability:Float, val mask:IntArray, val visible:Set<Int>,
    val boxes:List<Detection>, val numbers:List<Int?>, val digest:ByteArray,
    val models:String=MODEL_PAIR, val origin:String=NUMBER_ORIGIN, val pairStarts:List<Int?> = List(boxes.size){ null }
)
internal data class SavedVisit(val id:String,val created:Long,val frames:List<SavedFrame>) {
    val angles get()=frames.map { it.angle }
}
internal data class ArchiveIndex(val visits:List<SavedVisit>,val damaged:List<String>)

private fun DataOutputStream.frame(x:SavedFrame,withPairs:Boolean) {
    writeUTF(x.angle.name);writeLong(x.timestamp);writeUTF(x.source)
    writeUTF(x.mode);writeFloat(x.threshold);writeFloat(x.maximum);writeFloat(x.probability)
    writeUTF(x.models);writeUTF(x.origin)
    require(x.mask.size==4096 && x.digest.size==32 && x.numbers.size==x.boxes.size)
    x.mask.forEach { writeByte(it) }
    writeInt(x.visible.size)
    x.visible.forEach { writeByte(it) }
    writeInt(x.boxes.size)
    x.boxes.forEachIndexed { i,b ->
        writeFloat(b.left);writeFloat(b.top);writeFloat(b.right);writeFloat(b.bottom)
        writeFloat(b.confidence);writeByte(x.numbers[i] ?: 0)
        writeByte(b.seen);writeByte(b.compared)
    }
    if(withPairs) x.pairStarts.forEach { writeByte(it ?: 0) }
    write(x.digest)
}

private fun DataInputStream.frame(withCounts:Boolean,withPairs:Boolean):SavedFrame {
    fun size(max:Int)=readInt().also { require(it in 0..max) }
    fun unit()=readFloat().also { require(it in 0f..1f) }
    val angle=Angle.valueOf(readUTF())
    val time=readLong()
    val source=readUTF()
    val mode=readUTF()
    val threshold=unit()
    val maximum=unit()
    val probability=unit()
    val models=readUTF()
    val origin=readUTF()
    val mask=IntArray(4096) { readUnsignedByte() }
    val visible=List(size(32)) { readUnsignedByte() }.toSet()
    val numbers=mutableListOf<Int?>()
    val boxes=List(size(10000)) {
        val box=Detection(unit(),unit(),unit(),unit(),unit())
        numbers+=readUnsignedByte().takeIf { it!=0 }
        if(withCounts) box.copy(seen=readUnsignedByte(),compared=readUnsignedByte()) else box
    }
    val pairs=List(boxes.size) { if(withPairs) readUnsignedByte().takeIf { it!=0 } else null }
    val digest=ByteArray(32).also(::readFully)
    return SavedFrame(angle,time,source,mode,threshold,maximum,probability,mask,visible,boxes,numbers,digest,models,origin,pairs)
}

internal fun File.digest():ByteArray {
    val md=MessageDigest.getInstance("SHA-256")
    inputStream().buffered().use { input ->
        val bytes=ByteArray(65536)
        while(true) {
            val n=input.read(bytes)
            if(n<0) break
            md.update(bytes,0,n)
        }
    }
    return md.digest()
}

// Publish only complete visits. No external paths or patient names in file names.
internal class ArchiveStore(private val root:File) {
    private fun validateFrames(frames:List<SavedFrame>) {
        val known=frames.map { it.angle }.filter { it!=Angle.Partial }
        require(frames.size-known.size<=MAX_FRAGMENTS)
        for (angle in known.distinct()) {
            val group=frames.filter { it.angle==angle }
            require(group.size<=MAX_PER_VIEW)
            if (group.size>1) require((group.last().visible-group.first().visible).isNotEmpty())
        }
        for(f in frames) {
            require(f.pairStarts.size==f.boxes.size)
            f.pairStarts.forEachIndexed { i,n ->
                if(n!=null) require(f.numbers[i]==null && n%10 in 1..6 &&
                    (f.angle==Angle.Upper && n/10 in 1..2 || f.angle==Angle.Lower && n/10 in 3..4))
            }
        }
        for(f in frames) if(f.angle==Angle.Partial)
            require(f.visible.isEmpty() && f.mask.all { it==0 } && f.numbers.all { it==null })
    }

    private fun directory(id:String):File {
        require(UUID.fromString(id).toString()==id)
        return File(root,id)
    }

    @Synchronized fun save(count:Int,write:(Int,File)->SavedFrame):SavedVisit {
        require(count in 1..MAX_VISIT)
        val id=UUID.randomUUID().toString()
        val tmp=File(root,".writing-$id")
        check(tmp.mkdirs())
        try {
            val frames=List(count) { write(it,File(tmp,"$it.png")) }
            validateFrames(frames)
            require(frames.none { it.source.startsWith("Имитация") })
            val created=System.currentTimeMillis()
            val meta=File(tmp,"visit.bin")
            DataOutputStream(meta.outputStream().buffered()).use { out ->
                val withPairs=frames.any { it.pairStarts.any { n -> n!=null } }
                out.writeUTF(if(withPairs) "DentalCheck/3" else "DentalCheck/2");out.writeLong(created);out.writeInt(count)
                frames.forEach { out.frame(it,withPairs) }
            }
            File(tmp,"checksum").writeBytes(meta.digest())
            val visit=read(tmp,id)
            check(tmp.renameTo(directory(id)))
            return visit
        } finally { if(tmp.exists()) tmp.deleteRecursively() }
    }

    private fun read(dir:File,id:String):SavedVisit {
        val file=File(dir,"visit.bin")
        val hash=File(dir,"checksum")
        require(hash.length()==32L && hash.readBytes().contentEquals(file.digest()))
        return DataInputStream(file.inputStream().buffered()).use { input ->
            val format=input.readUTF()
            val withCounts=when(format) {
                "DentalCheck/1" -> false
                "DentalCheck/2", "DentalCheck/3" -> true
                else -> error("Unsupported visit format")
            }
            val created=input.readLong()
            val count=input.readInt().also { require(it in 1..MAX_VISIT) }
            val frames=List(count) {
                require(File(dir,"$it.png").length()>0L)
                input.frame(withCounts,format=="DentalCheck/3")
            }
            validateFrames(frames)
            SavedVisit(id,created,frames)
        }
    }

    @Synchronized fun list():ArchiveIndex {
        val visits=mutableListOf<SavedVisit>()
        val broken=mutableListOf<String>()
        if(!root.exists()) return ArchiveIndex(visits,broken)
        for(dir in checkNotNull(root.listFiles())) {
            if(dir.name.startsWith(".writing-") || dir.name.startsWith(".deleted-")) {
                check(dir.deleteRecursively())
                continue
            }
            if(runCatching { directory(dir.name) }.isFailure) continue
            runCatching { read(dir,dir.name) }.onSuccess { visits+=it }.onFailure { broken+=dir.name }
        }
        return ArchiveIndex(visits.sortedByDescending { it.created },broken)
    }

    fun image(visit:SavedVisit,index:Int):File {
        val file=File(directory(visit.id),"$index.png")
        require(visit.frames[index].digest.contentEquals(file.digest()))
        return file
    }

    @Synchronized fun delete(id:String) {
        val folder=directory(id)
        val removed=File(root,".deleted-$id")
        if(folder.exists()) check(folder.renameTo(removed))
        check(!removed.exists() || removed.deleteRecursively())
    }
}
