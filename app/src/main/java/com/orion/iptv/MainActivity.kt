package com.orion.iptv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import com.orion.iptv.ui.OrionMainScreen
import com.orion.iptv.ui.OrionViewModel

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: OrionViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
