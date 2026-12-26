package io.github.mrramdn.sevendy.core

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Everything the user has, as it is written to a file. */
@Serializable
data class Backup(
    val version: Int,
    /** Without the sessions that are as every week, because the timetable gives those. */
    val events: List<Event>,
    val timetable: Timetable,
    /** The earlier versions of an event, oldest first, by its id. */
    val history: Map<Long, List<EventChange>>,
    val notes: List<Note> = emptyList(),
) {
    companion object {
        /** Goes up when the app before it could not read the file any more. */
        const val VERSION = 1

        /** Null when [json] is something else, comes from a newer app, or cannot be saved. */
        fun parse(json: String): Backup? = try {
            sevendyJson.decodeFromString(serializer(), json).takeIf { it.version <= VERSION && it.canBeSaved }
        } catch (e: SerializationException) {
            null
        } catch (e: DateTimeException) {
            null
        }
    }

    /** The database takes no number twice. A class that changed for good has the same one with another first day. */
    private val canBeSaved: Boolean
        get() = events.distinctBy { it.id }.size == events.size &&
            timetable.classes.distinctBy { it.id to it.firstDay }.size == timetable.classes.size &&
            notes.distinctBy { it.id }.size == notes.size && notes.all { it.text.length <= Note.MOST_LETTERS }

    fun toJson(): String = sevendyJson.encodeToString(serializer(), this)
}

/** Writes a value of java.time as the text it gives itself: "2027-01-04", "13:20". */
internal open class AsText<T : Any>(name: String, private val parse: (String) -> T) : KSerializer<T> {
    override val descriptor = PrimitiveSerialDescriptor(name, PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): T = parse(decoder.decodeString())
}

internal object DateAsText : AsText<LocalDate>("sevendy.Date", { LocalDate.parse(it) })
internal object TimeAsText : AsText<LocalTime>("sevendy.Time", { LocalTime.parse(it) })
internal object MomentAsText : AsText<LocalDateTime>("sevendy.Moment", { LocalDateTime.parse(it) })
