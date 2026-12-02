// SettingsActivity — a tiny standalone Activity for the launcher's
// user-tweakable behaviour flags. Currently:
//
//   Auto-pull before game launch — when enabled AND a Steam token is
//     on file, tapping Launch runs a pull FIRST and only then starts
//     the game, so the player always boots on their freshest cloud
//     save — the same model Steam uses. analyzePull downloads files
//     where cloud is strictly newer; if a local save is newer than the
//     cloud, the conflict dialog asks the user to keep local or keep
//     remote (or cancel, which aborts the launch).
//
//   Auto-push on game exit — when enabled AND a Steam token is on
//     file, the launcher runs a `safe push` the next time it gains
//     focus after the user returned from playing the game. A conflict
//     (cloud newer than local) raises the same keep-local / keep-remote
//     dialog as the manual Push button; Cancel aborts, nothing uploads.
//
//   Perf overlay — dropdown for the in-game OnGUI HUD: off, minimal
//     (FPS only) or detailed.
//
// All toggles default to OFF so the launcher behaves identically to
// the manual-button-only baseline until the user opts in. Persisted
// via SettingsStore (SharedPreferences).

package dev.silksong.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.Switch

class SettingsActivity : Activity() {

    private lateinit var settings: SettingsStore
    private lateinit var swAutoPull: Switch
    private lateinit var swAutoPush: Switch
    private lateinit var swPerfLog: Switch
    private lateinit var swTouchOverlay: Switch
    private lateinit var swGogPull: Switch
    private lateinit var swGogPush: Switch
    private lateinit var btnGogAuth: Button
    private lateinit var tvGogStatus: android.widget.TextView
    private lateinit var swKeepScreenOn: Switch
    private lateinit var spPerfOverlay: Spinner

    private lateinit var swSkipIntro: Switch
    private lateinit var swDualScreen: Switch
    private lateinit var swShowTopHud: Switch
    private lateinit var swWideAspect: Switch
    private lateinit var btnClearBuild: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        settings = SettingsStore(this)

        val btnRestoreSaves: Button = findViewById(R.id.btn_restore_saves)
        btnRestoreSaves.setOnClickListener { chooseSnapshot() }
        swAutoPull = findViewById(R.id.sw_auto_pull)
        swAutoPush = findViewById(R.id.sw_auto_push)
        swPerfLog = findViewById(R.id.sw_perf_log)
        swTouchOverlay = findViewById(R.id.sw_touch_overlay)
        swGogPull = findViewById(R.id.sw_gog_pull)
        swGogPush = findViewById(R.id.sw_gog_push)
        btnGogAuth = findViewById(R.id.btn_gog_auth)
        tvGogStatus = findViewById(R.id.tv_gog_status)
        swKeepScreenOn = findViewById(R.id.sw_keep_screen_on)
        spPerfOverlay = findViewById(R.id.sp_perf_overlay)

        swSkipIntro = findViewById(R.id.sw_skip_intro)
        swDualScreen = findViewById(R.id.sw_dual_screen)
        swShowTopHud = findViewById(R.id.sw_show_top_hud)
        swWideAspect = findViewById(R.id.sw_wide_aspect)

        val btnBack: Button = findViewById(R.id.btn_settings_back)

        swAutoPull.isChecked = settings.autoPull
        swAutoPush.isChecked = settings.autoPush
        swPerfLog.isChecked = settings.perfLog
        swTouchOverlay.isChecked = settings.touchOverlay
        swGogPull.isChecked = settings.gogAutoPull && GogAuth.isSignedIn(this)
        swGogPush.isChecked = settings.gogAutoPush && GogAuth.isSignedIn(this)
        swKeepScreenOn.isChecked = settings.keepScreenOn
        spPerfOverlay.adapter = ArrayAdapter.createFromResource(
            this, R.array.settings_perf_overlay_modes, R.layout.settings_spinner_item,
        ).apply { setDropDownViewResource(R.layout.settings_spinner_dropdown_item) }
        spPerfOverlay.setSelection(settings.perfOverlayMode.ordinal, false)

        swSkipIntro.isChecked = settings.skipIntro
        swDualScreen.isChecked = settings.dualScreen
        swShowTopHud.isChecked = settings.showTopHud
        swShowTopHud.isEnabled = swDualScreen.isChecked
        swWideAspect.isChecked = settings.wideAspect

        // Persist on every toggle — no separate Save button; the
        // settings screen is tiny enough that "click to toggle" is
        // its own commit. setOnCheckedChangeListener fires for the
        // initial isChecked = ... assignment too, so set listeners
        // AFTER seeding the initial state to avoid logging spurious
        // writes.
        swAutoPull.setOnCheckedChangeListener { _, checked ->
            settings.autoPull = checked
            LauncherLog.log("Settings: auto-pull → $checked")
        }
        swAutoPush.setOnCheckedChangeListener { _, checked ->
            settings.autoPush = checked
            LauncherLog.log("Settings: auto-push → $checked")
        }
        swPerfLog.setOnCheckedChangeListener { _, checked ->
            settings.perfLog = checked
            LauncherLog.log("Settings: perf CSV log → $checked (takes effect on next game launch)")
        }
        swTouchOverlay.setOnCheckedChangeListener { _, checked ->
            settings.touchOverlay = checked
            LauncherLog.log("Settings: on-screen controls → $checked (takes effect on next game launch)")
        }
        swGogPull.setOnCheckedChangeListener { _, checked ->
            if (!GogAuth.isSignedIn(this)) {
                swGogPull.isChecked = false
                LauncherLog.log("GOG: not signed in; sign in first")
                return@setOnCheckedChangeListener
            }
            settings.gogAutoPull = checked
            LauncherLog.log("Settings: GOG auto-pull → $checked")
        }
        swGogPush.setOnCheckedChangeListener { _, checked ->
            if (!GogAuth.isSignedIn(this)) {
                swGogPush.isChecked = false
                LauncherLog.log("GOG: not signed in; sign in first")
                return@setOnCheckedChangeListener
            }
            settings.gogAutoPush = checked
            LauncherLog.log("Settings: GOG auto-push → $checked")
        }
        btnGogAuth.setOnClickListener { gogAuthClicked() }
        swKeepScreenOn.setOnCheckedChangeListener { _, checked ->
            settings.keepScreenOn = checked
            LauncherLog.log("Settings: keep screen on while playing → $checked (next game launch)")
        }
        findViewById<Button>(R.id.btn_last_benchmark).setOnClickListener { showLastBenchmark() }
        spPerfOverlay.setOnItemSelectedListener(object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                val mode = SettingsStore.PerfOverlayMode.values()[position]
                // Spinner reports its first layout as a selection too.
                if (mode == settings.perfOverlayMode) return
                settings.perfOverlayMode = mode
                LauncherLog.log("Settings: perf overlay → ${mode.name.lowercase()} (takes effect on next game launch)")
            }
            override fun onNothingSelected(parent: AdapterView<*>) {}
        })

        swSkipIntro.setOnCheckedChangeListener { _, checked ->
            settings.skipIntro = checked
            LauncherLog.log("Settings: skip intro → $checked (takes effect on next game launch)")
        }
        swDualScreen.setOnCheckedChangeListener { _, checked ->
            settings.dualScreen = checked
            swShowTopHud.isEnabled = checked
            LauncherLog.log("Settings: dual screen → $checked (next game launch; requires DualScreen build)")
        }
        swShowTopHud.setOnCheckedChangeListener { _, checked ->
            settings.showTopHud = checked
            LauncherLog.log("Settings: show health HUD on top screen → $checked (takes effect on next game launch)")
        }
        swWideAspect.setOnCheckedChangeListener { _, checked ->
            settings.wideAspect = checked
            LauncherLog.log("Settings: unlock aspect ratio → $checked (takes effect on next game launch)")
        }

        btnBack.setOnClickListener { finish() }

        btnClearBuild = findViewById(R.id.btn_clear_build)
        btnClearBuild.setOnClickListener { confirmClearBuild() }
        // Offered only when there is a build to clear. A destructive-looking
        // button that does nothing is worse than no button.
        btnClearBuild.isEnabled = BuildReset.hasBuild(this)
        btnClearBuild.alpha = if (btnClearBuild.isEnabled) 1f else 0.4f

        // The same screen the porting flow offers, because the person who
        // needs a log is as likely to have reached this screen as that one.
        findViewById<Button>(R.id.btn_settings_logs).setOnClickListener {
            startActivity(Intent(this, LogActivity::class.java))
        }

        findViewById<Button>(R.id.btn_settings_pad).setOnClickListener {
            startActivity(Intent(this, PadEditorActivity::class.java))
        }
    }

    /**
     * The last run benchmark, from the game's own CSV log.
     *
     * PerfOverlay appends one row per second while a session runs and flushes
     * a self-describing "# SUMMARY" line when the game is backgrounded: rows,
     * average and minimum FPS, average watts, energy per frame, the share of
     * seconds that hit the frame cap, and the p99 frametime average and worst
     * second. This shows that line beside the config stamps the CSV opens
     * with, exactly as the file recorded it -- a settings screen that
     * paraphrases a benchmark invites the question of what it changed.
     *
     * The newest file only. The perf directory is the launcher's own external
     * files dir, which this process can read freely.
     */
    private fun showLastBenchmark() {
        val perfDir = getExternalFilesDir(null)?.let { java.io.File(it, "perf") }
        val csv = perfDir?.listFiles()
            ?.filter { it.isFile && it.extension == "csv" }
            ?.maxByOrNull { it.lastModified() }

        val message: String = if (csv == null) {
            "No benchmark has been recorded yet.\n\nEnable \"Log performance to CSV\", play a session, " +
                "then close the game — the summary is written when you background it."
        } else {
            val text = runCatching { csv.readText() }.getOrDefault("")
            val lines = text.lineSequence().toList()
            val stamp = lines.firstOrNull { it.startsWith("# Silksong perf log") }?.removePrefix("# ")
            val device = lines.firstOrNull { it.startsWith("# device=") }?.removePrefix("# ")
            val gfx = lines.firstOrNull { it.startsWith("# gfx=") }?.removePrefix("# ")
            val target = lines.firstOrNull { it.startsWith("# targetFps=") }?.removePrefix("# ")
            val summary = lines.lastOrNull { it.startsWith("# SUMMARY") }?.removePrefix("# ")
            listOfNotNull(
                csv.name,
                stamp,
                device?.let { "device: $it" },
                gfx?.let { "gfx: $it" },
                target?.let { "target: $it" },
                summary?.let { "\n$it" } ?: "(no summary — the game was still running when this file was written)",
            ).joinToString("\n")
        }

        AlertDialog.Builder(this)
            .setTitle("Last run benchmark")
            .setMessage(message.ifEmpty { "(empty)" })
            .setPositiveButton("OK", null)
            .show()
    }

    /**
     * Asks first, and says what will and will not survive.
     *
     * The scary half of the sentence is what is kept, not what is deleted:
     * "clear data" on Android means the saves go too, and this is the same
     * words for a very different thing.
     */
    private fun confirmClearBuild() {
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_clear_build_title)
            .setMessage(R.string.settings_clear_build_message)
            .setNegativeButton(R.string.settings_cancel, null)
            .setPositiveButton(R.string.settings_clear_build_confirm) { _, _ -> clearBuild() }
            .show()
    }

    private fun clearBuild() {
        // Gigabytes across thousands of small files, so not on the main
        // thread -- and not cancellable either, because a half-deleted build
        // is the state this exists to get out of.
        val progress = AlertDialog.Builder(this)
            .setMessage(getString(R.string.settings_clear_build_working))
            .setCancelable(false)
            .show()

        Thread({
            var error: Throwable? = null
            try {
                BuildReset.clear(this)
            } catch (t: Throwable) {
                error = t
                LauncherLog.log("could not clear the build", t)
            }
            runOnUiThread {
                runCatching { progress.dismiss() }
                val failure = error
                if (failure != null) {
                    AlertDialog.Builder(this)
                        .setMessage(getString(R.string.settings_clear_build_failed,
                                              failure.message ?: failure.javaClass.simpleName))
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                    return@runOnUiThread
                }
                startPorting()
            }
        }, "clear-build").start()
    }

    /**
     * Back to the porting screen, with nothing stale behind it.
     *
     * SetupActivity is the app's entry point and works out what to show from
     * what is on disk, which is now "a game that needs building"; its onResume
     * re-reads that, so a reused instance is as correct as a new one.
     *
     * CLEAR_TOP finishes everything above it in the task -- this screen and the
     * launcher behind it, both of which are describing a game that no longer
     * exists -- and SINGLE_TOP delivers to the existing instance rather than
     * stacking a second. finishAffinity is deliberately not used: it would
     * close the task this has just started an activity into.
     */
    private fun startPorting() {
        try {
            startActivity(
                Intent(this, SetupActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
            finish()
        } catch (t: Throwable) {
            LauncherLog.log("could not open the porting screen: $t")
            finish()
        }
    }

    /**
     * Sign in / sign out of GOG cloud saves. A sign-in only counts when the
     * selected depot is a GOG build: the game id and the cloud folder come
     * from the depot's own goggame file, so a Steam depot never sees this
     * button do anything.
     */
    private fun gogAuthClicked() {
        val depot = DepotLocation.resolve(this)
        if (!GogCloud.isGogDepot(depot)) {
            LauncherLog.log("GOG: the selected depot is not a GOG build; no cloud saves to sync")
            return
        }
        if (GogAuth.isSignedIn(this)) {
            android.app.AlertDialog.Builder(this)
                .setTitle(R.string.settings_gog_sign_out)
                .setMessage("Cloud saves stay in GOG storage; only this device signs out.")
                .setPositiveButton("Sign out") { _, _ ->
                    GogAuth.signOut(this)
                    refreshGogUi()
                    LauncherLog.log("GOG: signed out")
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        val gogId = GogCloud.gogId(depot)
        if (gogId.isEmpty()) {
            LauncherLog.log("GOG: depot has no goggame id; cannot resolve the cloud bucket")
            return
        }
        startActivityForResult(
            Intent(this, GogLoginActivity::class.java)
                .putExtra(GogLoginActivity.EXTRA_GOG_ID, gogId),
            7123)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7123) {
            val ok = resultCode == GogLoginActivity.RESULT_SIGNED_IN
            LauncherLog.log("GOG sign-in: " + if (ok) "succeeded" else "did not finish")
            refreshGogUi()
        }
    }

    /** Signed-in state and button label are one call apart, everywhere. */
    private fun refreshGogUi() {
        val signed = GogAuth.isSignedIn(this)
        tvGogStatus.text = getString(
            if (signed) R.string.settings_gog_signed_in else R.string.settings_gog_signed_out)
        btnGogAuth.text = getString(
            if (signed) R.string.settings_gog_sign_out else R.string.settings_gog_sign_in)
        if (!signed) {
            swGogPull.isChecked = false
            swGogPush.isChecked = false
        }
    }

    /**
     * Pick a snapshot and put it back.
     *
     * A list rather than "restore the newest": the point of snapshots is that
     * the one you want is the one from before the mistake, which is rarely the
     * newest. The time shown is the one in the folder name, i.e. when the
     * snapshot was taken.
     */
    private fun chooseSnapshot() {
        val depot = DepotLocation.resolve(this)
        val list = SaveBackup.snapshots(depot)
        if (list.isEmpty()) {
            alert("No backups yet", "A snapshot is taken every time the game starts or ends.")
            return
        }
        val labels = list.map { snapshotLabel(it) }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Restore which save?")
            .setItems(labels) { _, which -> confirmRestore(list[which]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun snapshotLabel(folder: java.io.File): String {
        val text = try {
            val parsed = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                .parse(folder.name)
            java.text.SimpleDateFormat("d MMM · HH:mm", java.util.Locale.US).format(parsed!!)
        } catch (t: Throwable) {
            folder.name
        }
        val count = folder.listFiles()?.count { it.isFile } ?: 0
        return "$text   ·   $count file(s)"
    }

    private fun confirmRestore(folder: java.io.File) {
        android.app.AlertDialog.Builder(this)
            .setTitle("Restore ${snapshotLabel(folder)}?")
            .setMessage(
                "The current saves are snapshotted first, so this can be undone by restoring " +
                    "that new snapshot. The game must not be open.",
            )
            .setPositiveButton("Restore") { _, _ -> doRestore(folder) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun doRestore(folder: java.io.File) {
        val depot = DepotLocation.resolve(this)
        kotlin.concurrent.thread(name = "restore-saves") {
            val message = try {
                val n = SaveBackup.restore(this, depot, folder)
                "Restored $n file(s). Launch the game to see them."
            } catch (t: Throwable) {
                LauncherLog.log("saves: restore failed", t)
                "Could not restore: ${t.message}"
            }
            runOnUiThread { alert("Restore", message) }
        }
    }

    private fun alert(title: String, body: String) {
        android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton("OK", null)
            .show()
    }
}
