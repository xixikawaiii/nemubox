package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable
import android.provider.OpenableColumns
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.jakewharton.processphoenix.ProcessPhoenix
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.Executable
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.PublicDatabase
import io.nekohasekai.sagernet.databinding.LayoutBackupBinding
import io.nekohasekai.sagernet.databinding.LayoutImportBinding
import io.nekohasekai.sagernet.databinding.LayoutProgressBinding
import io.nekohasekai.sagernet.ktx.*
import kotlinx.coroutines.delay
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.nekohasekai.sagernet.utils.BackupHelper
import moe.matsuri.nb4a.utils.Util
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.*
import androidx.annotation.StringRes
import java.io.BufferedInputStream
import java.util.zip.ZipInputStream

internal object LocalBackupReader {
    const val MAX_BACKUP_BYTES = 20 * 1024 * 1024
    const val MAX_ZIP_ENTRIES = 16

    fun readBoundedBytes(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Payload exceeds size limit (${maxBytes / (1024 * 1024)} MB)")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    fun readBackupJsonFromZip(input: java.io.InputStream, maxBytes: Int = MAX_BACKUP_BYTES): String {
        ZipInputStream(BufferedInputStream(input)).use { zis ->
            var entries = 0
            while (entries < MAX_ZIP_ENTRIES) {
                val entry = zis.nextEntry ?: break
                entries++
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                val entryName = entry.name.replace('\\', '/')
                if (entryName.contains("..") || !entryName.endsWith(".json", ignoreCase = true)) {
                    zis.closeEntry()
                    continue
                }
                return readBoundedBytes(zis, maxBytes).toString(Charsets.UTF_8)
            }
        }
        throw IllegalArgumentException("Invalid backup archive: no JSON entry found")
    }

}

class BackupFragment : NamedFragment(R.layout.layout_backup) {

    private lateinit var backupData: ByteArray
    override fun name0() = app.getString(R.string.backup)

    var content = ""
    private val exportSettings = registerForActivityResult(ActivityResultContracts.CreateDocument()) { data ->
        if (data != null) {
            runOnDefaultDispatcher {
                try {
                    val resolver = (context ?: MessageStore.getCurrentActivity() ?: SagerNet.application).contentResolver
                    resolver.openOutputStream(data)!!.use { os ->
                        os.write(backupData)
                    }
                    onMainDispatcher {
                        safeSnackbar(R.string.action_export_msg)
                    }
                } catch (e: Exception) {
                    Logs.w(e)
                    onMainDispatcher {
                        safeSnackbar(e.readableMessage)
                    }
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val binding = LayoutBackupBinding.bind(view)

        binding.actionQuickBackup.setOnClickListener { button ->
            button.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val success = withContext(Dispatchers.IO) { BackupHelper.autoBackupLocal() }
                    showMessage(if (success) R.string.backup_local_success else R.string.backup_local_failed)
                } finally {
                    button.isEnabled = true
                }
            }
        }
        binding.actionExport.setOnClickListener {
            runOnDefaultDispatcher {
                backupData = doBackup(
                    binding.backupConfigurations.isChecked,
                    binding.backupRules.isChecked,
                    binding.backupSettings.isChecked
                )
                onMainDispatcher {
                    startFilesForResult(
                        exportSettings, "nemubox_backup_${Date().toLocaleString()}.json"
                    )
                }
            }
        }

        binding.actionShare.setOnClickListener {
            runOnDefaultDispatcher {
                backupData = doBackup(
                    binding.backupConfigurations.isChecked,
                    binding.backupRules.isChecked,
                    binding.backupSettings.isChecked
                )
                app.cacheDir.mkdirs()
                val cacheFile = File(
                    app.cacheDir, "nemubox_backup_${Date().toLocaleString()}.json"
                )
                cacheFile.writeBytes(backupData)
                onMainDispatcher {
                    startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("application/json")
                                .setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                .putExtra(
                                    Intent.EXTRA_STREAM, FileProvider.getUriForFile(
                                        app, BuildConfig.APPLICATION_ID + ".cache", cacheFile
                                    )
                                ), app.getString(R.string.abc_shareactionprovider_share_with)
                        )
                    )
                }

            }
        }

        binding.actionImportFile.setOnClickListener {
            startFilesForResult(importFile, "*/*")
        }


    }

    fun Parcelable.toBase64Str(): String {
        val parcel = Parcel.obtain()
        writeToParcel(parcel, 0)
        try {
            return Util.b64EncodeUrlSafe(parcel.marshall())
        } finally {
            parcel.recycle()
        }
    }

    private fun doBackup(
        profile: Boolean,
        rule: Boolean,
        setting: Boolean
    ): ByteArray {
        val out = JSONObject().apply {
            put("version", 1)
            if (profile) {
                val profiles = SagerDatabase.proxyDao.getAll()
                put("favorites", FavoriteNodes.export(profiles))
                put("profiles", JSONArray().apply {
                    profiles.forEach {
                        put(it.toBase64Str())
                    }
                })

                put("groups", JSONArray().apply {
                    SagerDatabase.groupDao.allGroups().forEach {
                        put(it.toBase64Str())
                    }
                })
            }
            if (rule) {
                put("rules", JSONArray().apply {
                    SagerDatabase.rulesDao.allRules().forEach {
                        put(it.toBase64Str())
                    }
                })
            }
            if (setting) {
                put("settings", JSONArray().apply {
                    io.nekohasekai.sagernet.utils.BackupCodec.exportSettingsWithDefaults(
                        io.nekohasekai.sagernet.utils.BackupCodec.filterExportableSettings(
                            PublicDatabase.kvPairDao.all()
                        )
                    ).forEach {
                        put(it.toBase64Str())
                    }
                })
            }
        }

        return out.toStringPretty().toByteArray(Charsets.UTF_8)
    }

    val importFile = registerForActivityResult(ActivityResultContracts.GetContent()) { file ->
        if (file != null) {
            runOnDefaultDispatcher {
                startImport(file)
            }
        }
    }

    suspend fun startImport(file: Uri) {
        val activity = requireActivity()
        val fileName = requireContext().contentResolver.query(file, null, null, null, null)
            ?.use { cursor ->
                cursor.moveToFirst()
                cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME).let(cursor::getString)
            }
            ?.takeIf { it.isNotBlank() } ?: file.pathSegments.last()
            .substringAfterLast('/')
            .substringAfter(':')

        if (!fileName.endsWith(".json") && !fileName.endsWith(".zip")) {
            onMainDispatcher {
                val res = (context ?: SagerNet.application).resources
                safeSnackbar(res.getString(R.string.backup_not_file, fileName))
            }
            return
        }

        try {
            val content = requireContext().contentResolver.openInputStream(file)!!.use { input ->
                if (fileName.endsWith(".zip", ignoreCase = true)) {
                    LocalBackupReader.readBackupJsonFromZip(input)
                } else {
                    LocalBackupReader.readBoundedBytes(input, LocalBackupReader.MAX_BACKUP_BYTES)
                        .toString(Charsets.UTF_8)
                }
            }

            val json = JSONObject(content)
            onMainDispatcher {
                val import = LayoutImportBinding.inflate(layoutInflater)
                if (io.nekohasekai.sagernet.utils.BackupCodec.resolveProfilesKey(json) == null) {
                    import.backupConfigurations.isVisible = false
                }
                if (!json.has("rules")) {
                    import.backupRules.isVisible = false
                }
                if (!json.has("settings")) {
                    import.backupSettings.isVisible = false
                }
                MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.backup_import)
                    .setView(import.root)
                    .setPositiveButton(R.string.backup_import) { _, _ ->
                        SagerNet.stopService()

                        val binding = LayoutProgressBinding.inflate(layoutInflater)
                        binding.content.text = getString(R.string.backup_importing)
                        val dialog = AlertDialog.Builder(requireContext())
                            .setView(binding.root)
                            .setCancelable(false)
                            .show()
                        runOnDefaultDispatcher {
                            runCatching {
                                finishImport(
                                    json,
                                    import.backupConfigurations.isChecked,
                                    import.backupRules.isChecked,
                                    import.backupSettings.isChecked
                                )
                                triggerFullRestart(requireContext())
                            }.onFailure {
                                Logs.w(it)
                                onMainDispatcher {
                                    dialog.dismiss()
                                    MessageStore.showMessage(activity, it.readableMessage)
                                }
                            }
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        } catch (e: Exception) {
            Logs.w(e)
            onMainDispatcher {
                MessageStore.showMessage(activity, e.readableMessage)
            }
        }
    }

    fun finishImport(
        content: JSONObject, profile: Boolean, rule: Boolean, setting: Boolean
    ) {
        val profileKey = io.nekohasekai.sagernet.utils.BackupCodec.resolveProfilesKey(content)
        val decodedProfiles = if (profile && profileKey != null) {
            val jsonProfiles = content.getJSONArray(profileKey)
            ArrayList<ProxyEntity>(jsonProfiles.length()).apply {
                for (i in 0 until jsonProfiles.length()) {
                    val data = Util.b64Decode(jsonProfiles.getString(i))
                    val parcel = Parcel.obtain()
                    try {
                        parcel.unmarshall(data, 0, data.size)
                        parcel.setDataPosition(0)
                        ProxyEntity.CREATOR.createFromParcel(parcel).takeIf { it.supportedByCore() }?.let { add(it) }
                    } finally {
                        parcel.recycle()
                    }
                }
            }
        } else null

        val decodedGroups = if (profile && profileKey != null) {
            val jsonGroups = content.getJSONArray("groups")
            ArrayList<ProxyGroup>(jsonGroups.length()).apply {
                for (i in 0 until jsonGroups.length()) {
                    val data = Util.b64Decode(jsonGroups.getString(i))
                    val parcel = Parcel.obtain()
                    try {
                        parcel.unmarshall(data, 0, data.size)
                        parcel.setDataPosition(0)
                        add(ProxyGroup.CREATOR.createFromParcel(parcel))
                    } finally {
                        parcel.recycle()
                    }
                }
            }
        } else null

        val decodedRules = if (rule && content.has("rules")) {
            val jsonRules = content.getJSONArray("rules")
            io.nekohasekai.sagernet.utils.BackupCodec.decodeRules(jsonRules) { b64 ->
                val data = Util.b64Decode(b64)
                val parcel = Parcel.obtain()
                try {
                    parcel.unmarshall(data, 0, data.size)
                    parcel.setDataPosition(0)
                    ParcelizeBridge.createRule(parcel)
                } finally {
                    parcel.recycle()
                }
            }
        } else null

        val decodedSettings = if (setting && content.has("settings")) {
            val jsonSettings = content.getJSONArray("settings")
            ArrayList<KeyValuePair>(jsonSettings.length()).apply {
                for (i in 0 until jsonSettings.length()) {
                    val data = Util.b64Decode(jsonSettings.getString(i))
                    val parcel = Parcel.obtain()
                    try {
                        parcel.unmarshall(data, 0, data.size)
                        parcel.setDataPosition(0)
                        add(KeyValuePair.CREATOR.createFromParcel(parcel))
                    } finally {
                        parcel.recycle()
                    }
                }
            }
        } else null

        if (decodedProfiles != null && decodedGroups != null || decodedRules != null) {
            SagerDatabase.instance.runInTransaction {
                if (decodedProfiles != null && decodedGroups != null) {
                    SagerDatabase.proxyDao.reset()
                    SagerDatabase.proxyDao.insert(decodedProfiles)
                    SagerDatabase.groupDao.reset()
                    SagerDatabase.groupDao.insert(decodedGroups)
                }
                if (decodedRules != null) {
                    SagerDatabase.rulesDao.reset()
                    SagerDatabase.rulesDao.insert(decodedRules)
                }
            }
        }
        if (decodedProfiles != null && decodedGroups != null) {
            FavoriteNodes.restore(decodedProfiles, content.optJSONArray("favorites"))
        }
        if (decodedSettings != null) {
            PublicDatabase.instance.runInTransaction {
                val dao = PublicDatabase.kvPairDao
                val settings = io.nekohasekai.sagernet.utils.BackupCodec.settingsForRestore(
                    current = dao.all(),
                    incoming = decodedSettings,
                )
                dao.reset()
                dao.insert(settings)
            }
        }
    }

    private fun showMessage(message: String) {
        MessageStore.showMessage(message)
    }

    private fun showMessage(@StringRes resId: Int) {
        MessageStore.showMessage(requireActivity(), resId)
    }

    private fun showMessage(@StringRes resId: Int, vararg args: Any) {
        MessageStore.showMessage(requireActivity(), resId, *args)
    }

}
