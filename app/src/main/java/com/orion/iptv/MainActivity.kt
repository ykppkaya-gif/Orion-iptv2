package com.orion.iptv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.orion.iptv.ui.OrionMainScreen
import com.orion.iptv.ui.OrionViewModel

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: OrionViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // TV Box için hızlı RAM ve Disk resim önbelleği
        val imageLoader = ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("orion_image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .crossfade(false)
            .build()
        Coil.setImageLoader(imageLoader)

        viewModel = ViewModelProvider(this)[OrionViewModel::class.java]

        setContent {
            OrionMainScreen(viewModel = viewModel)
        }
    }

    override fun onStop() {
        super.onStop()
        if (::viewModel.isInitialized) {
            viewModel.saveCurrentPlaybackProgress()
            viewModel.playerManager.exoPlayer.pause()
        }
    }
}
