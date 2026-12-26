package io.github.mrramdn.sevendy

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.os.Bundle
import io.github.mrramdn.sevendy.core.ReadReply
import io.github.mrramdn.sevendy.data.Choices
import io.github.mrramdn.sevendy.data.Consent
import io.github.mrramdn.sevendy.data.EventStore
import io.github.mrramdn.sevendy.net.InstallId
import io.github.mrramdn.sevendy.net.ReadClient
import io.github.mrramdn.sevendy.net.ReadRequest
import io.github.mrramdn.sevendy.net.ReadResult
import io.github.mrramdn.sevendy.remind.Notifications
import io.github.mrramdn.sevendy.remind.ReminderWork
import io.github.mrramdn.sevendy.widget.Widgets
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Holds the things the whole app shares. */
class SevendyApp : Application() {

    /** For work that has to finish even when the screen that started it is gone. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val store: EventStore by lazy { EventStore(this) { now() } }
    val consent: Consent by lazy { Consent(this) }
    val choices: Choices by lazy { Choices(this) }
    val widgets: Widgets by lazy { Widgets(this) }

    /** What time it is. A test puts another time here, to see the screens of a day that is known. */
    var now: () -> LocalDateTime = LocalDateTime::now

    /**
     * Asks the server. The client is made for each request, because [forgetEverything] gives the phone another install
     * id. A test puts its own answers here.
     */
    var send: suspend (ReadRequest) -> ReadResult =
        { ReadClient(BuildConfig.SERVER_URL, InstallId.of(this)).read(it) }

    private class LastReply(val request: ReadRequest, val reply: ReadReply)

    /** Only in memory, so that a sheet closed by accident opens again without another reading. */
    @Volatile
    private var lastReply: LastReply? = null

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        // The first value comes at once, so this covers the start of the app as well as every write.
        scope.launch {
            store.version.collect {
                widgets.redraw()
                ReminderWork.refresh(this@SevendyApp)
            }
        }
        registerActivityLifecycleCallbacks(FrontWatcher {
            scope.launch { ReminderWork.refresh(this@SevendyApp) }
        })
    }

    /** Another theme or size of the text. The home screen draws the widget, and does not notice that by itself. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        scope.launch { widgets.redraw() }
    }

    /** Sends an announcement to the server. The caller makes sure that there is a consent. */
    suspend fun read(request: ReadRequest): ReadResult {
        val result = send(request)
        // The consent can be withdrawn while the server is still reading.
        if (result is ReadResult.Found && consent.givenOn != null) lastReply = LastReply(request, result.reply)
        return result
    }

    /** The answer the app still has for this announcement, or null. */
    fun answerTo(request: ReadRequest): ReadReply? = lastReply?.takeIf { it.request == request }?.reply

    fun withdrawConsent() {
        consent.withdraw()
        lastReply = null
    }

    /** "Hapus semua data". The alarm goes with the refresh that follows every write. */
    suspend fun forgetEverything() {
        // First, because a phone without free space refuses it, and then nothing else may be gone either.
        store.clear()
        withdrawConsent()
        choices.forget()
        InstallId.forget(this)
        Notifications.clearAll(this)
    }
}

/**
 * Calls [onFront] each time a screen comes to the front. Not onActivityStarted: the question for the permission to
 * notify only pauses the screen below it, and a reminder that waited for that permission has to come right after it.
 */
private class FrontWatcher(private val onFront: () -> Unit) : Application.ActivityLifecycleCallbacks {

    override fun onActivityResumed(activity: Activity) = onFront()

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
