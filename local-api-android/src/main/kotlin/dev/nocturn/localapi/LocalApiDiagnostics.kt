package dev.nocturn.localapi

/**
 * Everything needed to explain why the embedded runtime is not serving requests, without
 * pulling logcat or a debuggable build off the device. Contains no credentials.
 */
data class LocalApiDiagnostics(
    /** Kernel page size reported by `sysconf(_SC_PAGESIZE)`. */
    val pageSizeBytes: Long,
    /** False when this device cannot load the 4096-byte-aligned `libnode.so`. */
    val pageSizeSupported: Boolean,
    val supportedAbis: List<String>,
    val sdkInt: Int,
    val androidRelease: String,
    /** Content hash of the installed JavaScript bundle, or null when assets are unreadable. */
    val bundleVersion: String?,
    /** Node version recorded in `startup-error.log`, when a JavaScript startup failure happened. */
    val nodeVersion: String?,
    val runtimeState: String,
    /** Redacted startup failure text. May contain request parameters; treat it as private. */
    val startupError: String?,
) {
    val pageSizeKib: Long get() = pageSizeBytes / 1024
    val isSixteenKilobyteDevice: Boolean get() = pageSizeBytes > LocalApiRuntime.SUPPORTED_PAGE_SIZE
}

internal fun LocalApiRuntimeState.describe(): String = when (this) {
    LocalApiRuntimeState.Idle -> "未启动"
    LocalApiRuntimeState.Preparing -> "准备资源"
    LocalApiRuntimeState.Starting -> "启动 Node 运行时"
    is LocalApiRuntimeState.Ready -> "已就绪（端口 $port）"
    is LocalApiRuntimeState.Failed -> buildString {
        append("启动失败：").append(message)
        if (processRestartRequired) append("（需重启应用进程）")
    }
}
