package dev.nocturn.app.playback

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import java.lang.reflect.Constructor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * SDK-free 小米妙播 (MiPlay) integration: cast-state detection through the documented
 * `Settings.Global` key and an optional device-picker through the vendor SDK when it is present.
 *
 * Xiaomi's public documentation says apps that implement a standard Android `MediaSession` are
 * already recognised by MiPlay: the system mirrors the session metadata and audio route without
 * any vendor code. The official `com.mi.milink:miplay-open-sdk` is distributed through a Xiaomi
 * vendor Maven repository that requires a Xiaomi developer account and an extra repository entry,
 * so it is deliberately not bundled here. The only feature that needs the SDK is the in-app route
 * picker; this controller therefore degrades gracefully — [supported] and [casting] rely on
 * platform signals that exist on every device, and [openRoutePicker] tries the documented vendor
 * API reflectively only when its classes happen to be loadable, returning [Result.NoSdk] otherwise.
 *
 * The class is cheap to construct and safe on non-Xiaomi hardware: a missing ROM key simply keeps
 * [casting] false and the content observer receives no notifications.
 */
class MiPlayController(context: Context) {
    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver
    private val mutableCasting = MutableStateFlow(readCastState())

    /** True on Xiaomi-family ROMs or when the MiPlay SDK classes are present. */
    val supported: Boolean = isXiaomiFamily() || SDK_CLASS_NAMES.any(::isClassAvailable)

    /** True while the system reports an active MiPlay cast (`miplay_audio_cast_state` == 1). */
    val casting: StateFlow<Boolean> = mutableCasting.asStateFlow()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            mutableCasting.value = readCastState()
        }
    }

    private var observerRegistered = false

    init {
        observerRegistered = runCatching {
            contentResolver.registerContentObserver(CAST_STATE_URI, false, observer)
            true
        }.getOrDefault(false)
    }

    /**
     * Opens the vendor MiPlay route picker when the SDK is available on the device.
     *
     * The documented manager is an `int openRoutePicker()` call. Because the SDK is not linked,
     * the class, constructor and method are resolved reflectively; the vendor return code maps to
     * [Result] (`0` opened, `-1` unsupported, `-2` permission denied). Every failure — missing
     * class, linkage error, constructor signature drift, vendor exception — is contained here so a
     * cast button can never crash the player; unsupported devices report [Result.NoSdk].
     */
    fun openRoutePicker(): Result {
        var classFound = false
        for (className in SDK_CLASS_NAMES) {
            val type = classOf(className) ?: continue
            classFound = true
            val result = runCatching { invokeRoutePicker(type) }.getOrNull()
            if (result != null) return result
        }
        return if (classFound) Result.Unsupported else Result.NoSdk
    }

    /** Stops observing the system cast state; the controller is unusable afterwards. */
    fun close() {
        if (!observerRegistered) return
        observerRegistered = false
        runCatching { contentResolver.unregisterContentObserver(observer) }
    }

    // ---------------------------------------------------------------------------------------
    // Reflectively resolved vendor picker
    // ---------------------------------------------------------------------------------------

    private fun invokeRoutePicker(type: Class<*>): Result? {
        val manager = runCatching { createManager(type) }.getOrNull() ?: return null
        val method = runCatching { type.getMethod(METHOD_OPEN_ROUTE_PICKER) }.getOrNull() ?: return null
        val returned = runCatching { method.invoke(manager) }.getOrNull() ?: return null
        val code = when (returned) {
            is Int -> returned
            is Number -> returned.toInt()
            is String -> returned.toIntOrNull()
            else -> null
        } ?: return Result.Unsupported
        return when (code) {
            RESULT_OPENED -> Result.Opened
            RESULT_PERMISSION_DENIED -> Result.PermissionDenied
            // -1 and any unknown vendor value are treated as "no picker on this build".
            else -> Result.Unsupported
        }
    }

    private fun createManager(type: Class<*>): Any? {
        for (constructor in type.declaredConstructors) {
            val arguments = constructorArguments(constructor) ?: continue
            runCatching { constructor.isAccessible = true }
            runCatching { constructor.newInstance(*arguments) }.getOrNull()?.let { return it }
        }
        return null
    }

    /** Builds the documented `(Context)` / `(Context, String)` constructor arguments. */
    private fun constructorArguments(constructor: Constructor<*>): Array<Any>? {
        val parameters = constructor.parameterTypes
        return when {
            parameters.size == 1 && parameters[0] == Context::class.java ->
                arrayOf<Any>(appContext)
            parameters.size == 2 &&
                parameters[0] == Context::class.java &&
                parameters[1] == String::class.java ->
                arrayOf<Any>(appContext, APP_REFERENCE)
            else -> null
        }
    }

    // ---------------------------------------------------------------------------------------
    // Platform signals
    // ---------------------------------------------------------------------------------------

    private fun isXiaomiFamily(): Boolean = XIAOMI_MARKERS.any { marker ->
        Build.MANUFACTURER?.contains(marker, ignoreCase = true) == true ||
            Build.BRAND?.contains(marker, ignoreCase = true) == true
    }

    private fun isClassAvailable(className: String): Boolean = classOf(className) != null

    /** Loads a vendor class without running its static initialiser during capability probing. */
    private fun classOf(className: String): Class<*>? = runCatching {
        Class.forName(className, false, MiPlayController::class.java.classLoader)
    }.getOrNull()

    private fun readCastState(): Boolean = runCatching {
        Settings.Global.getInt(contentResolver, CAST_STATE_KEY, CAST_STATE_IDLE) == CAST_STATE_ACTIVE
    }.getOrDefault(false)

    enum class Result { Opened, Unsupported, PermissionDenied, NoSdk }

    private companion object {
        /** Documented MiPlay manager class names, probed in order. */
        val SDK_CLASS_NAMES = listOf(
            "com.mi.milink.miplay.MiplayAudioManager",
            "com.mi.milink.miplay.MiPlayAudioManager",
        )
        val XIAOMI_MARKERS = listOf("xiaomi", "redmi", "poco")

        const val METHOD_OPEN_ROUTE_PICKER = "openRoutePicker"
        const val APP_REFERENCE = "nocturn"
        const val CAST_STATE_KEY = "miplay_audio_cast_state"
        const val CAST_STATE_IDLE = 0
        const val CAST_STATE_ACTIVE = 1
        const val RESULT_OPENED = 0
        const val RESULT_PERMISSION_DENIED = -2
        val CAST_STATE_URI = Settings.Global.getUriFor(CAST_STATE_KEY)
    }
}
