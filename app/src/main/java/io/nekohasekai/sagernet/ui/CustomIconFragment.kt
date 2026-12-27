package io.nekohasekai.sagernet.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.LayoutCustomIconBinding
import io.nekohasekai.sagernet.ktx.app
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object CustomAppIcon {
    fun source(context: Context) = File(context.noBackupFilesDir, "app-icon.original")
    fun preview(context: Context, side: Int) = PageWallpapers.preview(source(context), side, side)
}

class CustomIconFragment : NamedFragment(R.layout.layout_custom_icon) {
    override fun name0() = app.getString(R.string.nb_app_icon)
    private var work: Job? = null
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && view != null) render(uri)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = LayoutCustomIconBinding.bind(view)
        binding.chooseIcon.setOnClickListener { picker.launch(arrayOf("image/*")) }
        binding.resetIcon.setOnClickListener { render(reset = true) }
        binding.pinIcon.setOnClickListener { render(pin = true) }
        render()
    }

    private fun render(uri: Uri? = null, reset: Boolean = false, pin: Boolean = false) {
        val binding = LayoutCustomIconBinding.bind(requireView())
        val ctx = requireContext().applicationContext
        val file = CustomAppIcon.source(ctx)
        val side = binding.preview.layoutParams.width
        work?.cancel()
        work = viewLifecycleOwner.lifecycleScope.launch {
            binding.chooseIcon.isEnabled = false
            binding.pinIcon.isEnabled = false
            binding.resetIcon.isEnabled = false
            fun notice(id: Int) = Snackbar.make(binding.root, id, Snackbar.LENGTH_LONG).show()
            try {
                if (uri != null) PageWallpapers.storeOriginal(ctx, file, uri)
                if (reset && !withContext(Dispatchers.IO) { !file.exists() || file.delete() }) throw IOException()
                val image = withContext(Dispatchers.IO) { CustomAppIcon.preview(ctx, side) }
                if (image == null) binding.preview.setImageResource(R.drawable.nemubox_art)
                else binding.preview.setImageBitmap(image)
                if (!pin) return@launch
                if (!ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)) {
                    notice(R.string.custom_icon_pin_shortcut_not_supported)
                    return@launch
                }
                val size = ShortcutManagerCompat.getIconMaxWidth(ctx).takeIf { it > 0 } ?: side
                val icon = withContext(Dispatchers.IO) { CustomAppIcon.preview(ctx, size) } ?: throw IOException()
                val shortcut = ShortcutInfoCompat.Builder(ctx, "custom_icon_shortcut")
                    .setShortLabel(getString(R.string.app_name))
                    .setIcon(IconCompat.createWithBitmap(icon))
                    .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
                    .build()
                // Reuse the same ID when a previous version already pinned a shortcut.
                ShortcutManagerCompat.updateShortcuts(ctx, listOf(shortcut))
                if (ShortcutManagerCompat.requestPinShortcut(ctx, shortcut, null)) {
                    notice(R.string.nb_confirm_pin)
                } else notice(R.string.custom_icon_pin_shortcut_not_supported)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                notice(R.string.nb_icon_error)
            } catch (_: OutOfMemoryError) {
                notice(R.string.nb_icon_error)
            } finally {
                binding.chooseIcon.isEnabled = true
                binding.resetIcon.isEnabled = file.exists()
                binding.pinIcon.isEnabled = file.exists()
            }
        }
    }
}
