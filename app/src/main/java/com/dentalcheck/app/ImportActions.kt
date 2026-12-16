package com.dentalcheck.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun ImportActions(gallery:()->Unit,video:()->Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf(Triple("Фото",R.drawable.ic_album,gallery), Triple("Видео",R.drawable.ic_film,video)).forEach { (text,id,action) ->
            OutlinedButton(action,Modifier.weight(1f).heightIn(min=52.dp),shape=Panel,contentPadding=PaddingValues(8.dp)) {
                Glyph(id,size=21.dp)
                Spacer(Modifier.width(8.dp))
                Text(text)
            }
        }
    }
}
