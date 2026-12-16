package com.dentalcheck.app

internal const val FIRST_ROWS=7
internal const val MORE_ROWS=22
internal const val FIRST_TABLE=562
internal const val NEXT_TABLE=104
internal const val TABLE_HEADER=32
internal const val ROW_HEIGHT=30

internal data class ReportRow(val image: Int, val zone: Int, val tooth: String) {
    private val first get() = tooth.substringBefore(' ').toIntOrNull()
    val order get() = first ?: Int.MAX_VALUE
    val position get() = when(first?.div(10)) {
        1 -> "Вверху справа"
        2 -> "Вверху слева"
        3 -> "Внизу слева"
        4 -> "Внизу справа"
        else -> "—"
    }
}

internal data class ReportSheet(val rows: List<ReportRow>, val photoStart:Int=0)
internal fun formulaSide(ids:Set<Int>,quadrant:Int):String {
    val teeth=ids.filter { it/10==quadrant && it%10 in 1..8 }.sorted()
    val ordered=if(quadrant==1 || quadrant==4) teeth.reversed() else teeth
    return ordered.joinToString("  ").ifEmpty { "—" }
}

internal fun reportPages(numbers: List<List<Int?>>, pairs: List<List<Int?>>): List<ReportSheet> {
    require(numbers.size==pairs.size)
    val rows=numbers.flatMapIndexed { image,teeth ->
        require(teeth.size==pairs[image].size)
        teeth.mapIndexed { i,number ->
            val label=number?.toString() ?: pairs[image][i]?.let { "$it или ${it+1}" } ?: "—"
            ReportRow(image,i+1,label)
        }
    }.sortedBy { it.order }
    if(rows.isEmpty() && numbers.size>FIRST_ROWS)
        return listOf(ReportSheet(emptyList()))+(FIRST_ROWS until numbers.size step MORE_ROWS).map { ReportSheet(emptyList(),it) }
    return listOf(ReportSheet(rows.take(FIRST_ROWS))) + rows.drop(FIRST_ROWS).chunked(MORE_ROWS).map(::ReportSheet)
}

internal fun photoPageAt(sheets:List<ReportSheet>,page:Int,x:Float,y:Float,imageCount:Int):Int? {
    val sheet=sheets.getOrNull(page) ?: return null
    if(x !in 34f..561f) return null
    val offset=y-(if(page==0) FIRST_TABLE else NEXT_TABLE)-TABLE_HEADER
    if(offset<0) return null
    val i=(offset/ROW_HEIGHT).toInt()
    if(i>=(if(page==0) FIRST_ROWS else MORE_ROWS)) return null
    val image=if(sheet.rows.isEmpty()) i+sheet.photoStart else sheet.rows.getOrNull(i)?.image ?: return null
    return if(image in 0 until imageCount) sheets.size+image else null
}
