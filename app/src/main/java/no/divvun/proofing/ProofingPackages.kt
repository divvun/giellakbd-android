package no.divvun.proofing

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.android.inputmethod.latin.BuildConfig
import com.android.inputmethod.latin.R
import io.sentry.Sentry
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import no.divvun.pahkat.Action
import no.divvun.pahkat.Channel
import no.divvun.pahkat.Config
import no.divvun.pahkat.Message
import no.divvun.pahkat.PahkatClient
import no.divvun.pahkat.PahkatException
import no.divvun.pahkat.RunResult
import no.divvun.pahkat.RunState
import no.divvun.pahkat.Step
import timber.log.Timber
import java.io.File

/** What is installed and what is under way, for the settings and the keyboard to show. */
data class ProofingStatus(
        val installed: Set<String> = emptySet(),
        val run: ProofingRun? = null,
        /** Why the last run failed. */
        val failure: String? = null,
        /** The packages the server does not have yet. */
        val unavailable: Set<String> = emptySet(),
        /** The installed packages whose bundle did not open. */
        val broken: Set<String> = emptySet(),
        /** The bytes an update would download, where updates wait to be asked for. */
        val updateBytes: Long? = null
)

sealed interface ProofingRun {
    object Checking : ProofingRun
    data class WaitingForWifi(val bytes: Long) : ProofingRun
    data class Downloading(val downloaded: Long, val total: Long) : ProofingRun
    object Installing : ProofingRun
}

/**
 * The proofing packages the enabled keyboards spell with, and the runs that install and update
 * them. Nothing else in the app calls Pahkat.
 *
 * Call it on the main thread; only [box] and [reportOpened] are for any thread.
 */
@SuppressLint("StaticFieldLeak") // It holds the application's context.
object ProofingPackages : PahkatClient.Listener {
    private lateinit var context: Context
    private var client: PahkatClient? = null
    private val scope = MainScope()

    @Volatile
    private var boxes: Map<String, File> = emptyMap()

    /** Whether the run is one that updates what is installed. */
    private var updating = false

    /** The bytes the run had to download when it began, or when this process first saw it. */
    private var toDownload = 0L

    private val current = MutableLiveData(ProofingStatus())
    val status: LiveData<ProofingStatus> get() = current

    private val channel: Channel
        get() = when (ProofingBundles.channel) {
            "dev" -> Channel.Dev
            "testing" -> Channel.Testing
            else -> Channel.Stable
        }

    /** Development builds have no patches, so an update is the whole package again. */
    private val updatesByItself get() = channel != Channel.Dev

    /** Without a client the keyboards work, with no suggestions but the personal dictionary's. */
    fun open(application: Context) {
        context = application
        try {
            PahkatClient.init(application)
            val keys = application.assets.open("pahkat-keys.styx").use { it.readBytes() }
            val directory = File(application.noBackupFilesDir, "proofing").path
            client = PahkatClient.open(directory, keys, "pahkat-keyboard", BuildConfig.VERSION_NAME)
                    .also { it.listener = this }
        } catch (e: PahkatException) {
            report(e)
            set { copy(failure = e.message) }
            return
        }
        configure()
        readInstalled()
        set { copy(run = runUnderWay(), failure = client?.lastResult?.let(::failureOf)) }
    }

    /** The installed box of a package. */
    fun box(packageId: String): File? = boxes[packageId]

    /** Whether the bundle of an installed package opened. */
    fun reportOpened(packageId: String, opened: Boolean) = ContextCompat.getMainExecutor(context).execute {
        if (opened) OldClient.removeFiles(context)
        set { copy(broken = if (opened) broken - packageId else broken + packageId) }
    }

    /** For the keyboard, each time it opens: Android does not say when one is turned on or off. */
    fun followKeyboards() {
        val status = current.value!!
        if (client == null || status.run != null) return
        if ((missing() - status.unavailable + unneeded()).isNotEmpty()) UpdateWorker.scheduleNow(context)
    }

    /**
     * Installs what the enabled keyboards need, removes what none needs any more, and updates the
     * rest or says that it could.
     */
    fun refresh() {
        if (updatesByItself) {
            start(wanted(), update = true)
        } else {
            start(missing(), update = false)
            checkForUpdate()
        }
    }

    fun update() = start(wanted(), update = true)

    fun downloadOnMobileData() {
        client?.allowAnyNetwork()
    }

    private fun wanted() = context.enabledKeyboards().map { it.proofing.packageId }.toSet()

    private fun missing() = wanted() - boxes.keys

    /**
     * The installed packages whose last keyboard was turned off. There are none while no keyboard is
     * left on, since that may be for a moment only, and each package is a large download.
     */
    private fun unneeded(): Set<String> {
        val needed = context.chosenKeyboards().map { it.proofing.packageId }.toSet()
        return if (needed.isEmpty()) emptySet() else boxes.keys.intersect(ProofingBundles.packageIds) - needed
    }

    private fun start(install: Set<String>, update: Boolean) {
        val client = client ?: return
        val remove = unneeded()
        if ((install + remove).isEmpty() || runUnderWay() != null) return
        toDownload = 0
        updating = update
        try {
            client.startRun(install.toList(), remove.toList(), update = update)
            set { copy(run = ProofingRun.Checking, failure = null) }
        } catch (e: PahkatException) {
            report(e)
            set { copy(failure = e.message) }
        }
    }

    private fun checkForUpdate() {
        val client = client ?: return
        if (boxes.isEmpty()) return
        set { copy(run = run ?: ProofingRun.Checking) }
        scope.launch {
            try {
                val plan = client.check(remove = unneeded().toList())
                val updates = plan.actions.any { it.step == Step.Update }
                set { copy(updateBytes = plan.bytesToDownload.takeIf { updates }) }
            } catch (e: PahkatException) {
                Timber.w(e, "Could not check for updates")
                set { copy(failure = e.message) }
            }
            set { copy(run = runUnderWay()) }
        }
    }

    private fun configure() {
        val client = client ?: return
        val config = Config(context.getString(R.string.pahkat_server), channel)
        try {
            if (currentConfig(client) != config) client.setConfig(config.server, config.channel)
        } catch (e: PahkatException) {
            report(e)
        }
    }

    private fun currentConfig(client: PahkatClient): Config? = try {
        client.config()
    } catch (e: PahkatException) {
        if (e.code != "no-config") throw e
        null
    }

    private fun readInstalled() {
        val installed = try {
            client?.installedPackages().orEmpty()
        } catch (e: PahkatException) {
            report(e)
            return
        }
        boxes = installed.mapNotNull { installedPackage ->
            installedPackage.path?.let { installedPackage.id to File(it, "package.pkt.box") }
        }.toMap()
        set { copy(installed = boxes.keys) }
    }

    /** The run as the client has it, which may be one an earlier process began. */
    private fun runUnderWay(): ProofingRun? {
        val client = client ?: return null
        return when (client.runState) {
            RunState.Idle, RunState.Ended -> null
            RunState.Planning -> ProofingRun.Checking
            RunState.Applying -> ProofingRun.Installing
            RunState.Downloading -> {
                val left = client.bytesToDownload
                toDownload = maxOf(toDownload, left)
                when {
                    client.isWaitingForUnmeteredNetwork -> ProofingRun.WaitingForWifi(left)
                    left > 0 -> ProofingRun.Downloading(toDownload - left, toDownload)
                    else -> ProofingRun.Installing
                }
            }
        }
    }

    override fun onPlanned(actions: List<Action>, messages: List<Message>) {
        messages.forEach { Timber.i("Pahkat ${it.level}: ${it.text}") }
        set { copy(run = runUnderWay()) }
    }

    override fun onWaitingForUnmeteredNetwork(waiting: Boolean) = set { copy(run = runUnderWay()) }

    override fun onProgress(packageId: String, downloaded: Long, total: Long?) = set { copy(run = runUnderWay()) }

    override fun onFinished(packageId: String, step: Step) {
        readInstalled()
        Spellers.reload(packageId)
    }

    override fun onEnded(result: RunResult) {
        readInstalled()
        val failure = result.failure
        if (failure != null && !result.stopped) {
            report(failure)
            UpdateWorker.scheduleRetry(context)
        }
        set {
            copy(run = null, failure = failureOf(result), unavailable = result.unavailable.toSet(),
                    updateBytes = updateBytes.takeUnless { updating && failure == null })
        }
        followKeyboards()
    }

    private fun failureOf(result: RunResult) = result.failure?.takeIf { !result.stopped }?.message

    private fun set(change: ProofingStatus.() -> ProofingStatus) {
        current.value = current.value!!.change()
    }

    private fun report(error: Throwable) {
        Timber.e(error)
        Sentry.captureException(error)
    }
}
