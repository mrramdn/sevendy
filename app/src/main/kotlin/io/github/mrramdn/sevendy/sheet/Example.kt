package io.github.mrramdn.sevendy.sheet

import android.content.Context
import io.github.mrramdn.sevendy.core.ReadReply
import io.github.mrramdn.sevendy.core.sevendyJson
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A message with a fixed answer, to show what Sevendy does before anything is sent. */
class Example(val text: String, val reply: ReadReply) {

    companion object {

        fun load(context: Context): Example =
            from(context.assets.open("example.json").use { it.readBytes().decodeToString() })

        internal fun from(json: String): Example {
            val parts = sevendyJson.parseToJsonElement(json).jsonObject
            return Example(
                text = parts.getValue("text").jsonPrimitive.content,
                reply = sevendyJson.decodeFromJsonElement(ReadReply.serializer(), parts.getValue("reply")),
            )
        }
    }
}
