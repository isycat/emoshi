package com.isycat.emoshi.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.runWindows
import com.isycat.emoshi.EmojiIndex
import com.isycat.emoshi.Session
import com.isycat.emoshi.picker.PickerStyle
import com.isycat.emoshi.picker.SuggestionList

/** The picker as it stands after typing the first argument (":smi" by default), in an ordinary window. */
fun main(args: Array<String>) {
    val session = Session(EmojiIndex.gitHub)
    for (char in args.firstOrNull() ?: ":smi") session.type(char)
    var suggestions by mutableStateOf(session.suggestions)
    val style = PickerStyle.Ditto.copy(emojiFont = systemEmojiFont())
    Window("emoshi preview", DpSize(352.dp, 308.dp)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF111118)).padding(24.dp)) {
            suggestions?.let { shown ->
                SuggestionList(
                    shown,
                    onSelect = {
                        session.select(it)
                        suggestions = session.suggestions
                    },
                    onPick = { window.close() },
                    style = style,
                )
            }
        }
    }
    runWindows()
}
