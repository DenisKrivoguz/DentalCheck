package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class ToothLinkTest {
    private val zone=Detection(.10f,.6f,.28f,.8f,.9f)
    private fun arch(a:Angle=Angle.Upper) = LayoutPrediction(a,.98f,IntArray(4096),setOf(16,26))
    private fun vote(vararg ids:Int)=FloatArray(4096*33){ if ((it%33) in ids) 14f else 0f }
    @Test fun reflectBothJaws(){
        for(i in 0..32) assertEquals(i,ToothLinker.reflect(ToothLinker.reflect(i)))
        assertEquals(26,fdi(ToothLinker.reflect(6)))
        assertEquals(46,fdi(ToothLinker.reflect(22)))
    }
    @Test fun supportedVisibleNumberOnly(){
        assertEquals(ToothLink(16),ToothLinker.link(arch(),zone,vote(6),vote(14)))
        assertEquals(ToothLink(),ToothLinker.link(arch(),zone,vote(5),vote(13)))
        assertEquals(ToothLink(),ToothLinker.link(arch(),zone,vote(6),vote(6)))
        assertEquals(ToothLink(),ToothLinker.link(arch(),zone,vote(8),vote(16)))
    }
    @Test fun oneAreaTwoPossibleNumbers(){
        assertEquals(ToothLink(pairStart=15),ToothLinker.link(arch(),zone,vote(5,6),vote(13,14)))
        assertEquals(ToothLink(),ToothLinker.link(arch(),zone,vote(4,6),vote(12,14)))
        assertEquals(ToothLink(),ToothLinker.link(arch(),zone,vote(6,7),vote(13,14)))
    }
    @Test fun guardFragmentWrongJawAndBackground(){
        for(a in listOf(Angle.Front,Angle.Lower,Angle.Partial))
            assertEquals(ToothLink(),ToothLinker.link(arch(a),zone,vote(6),vote(14)))
        assertEquals(ToothLink(),ToothLinker.link(arch(),zone,vote(0),vote(0)))
        assertEquals(ToothLink(),ToothLinker.link(arch(),zone.copy(right=.11f),vote(6),vote(14)))
    }
    @Test fun strictMatchWins(){
        val layout=arch()
        layout.mask.fill(16)
        assertEquals(ToothLink(16),ToothLinker.link(layout,zone,vote(4),vote(12)))
    }
}
