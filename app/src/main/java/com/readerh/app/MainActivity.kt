package com.readerh.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import com.readerh.app.ui.LibraryScreen
import com.readerh.app.ui.LibraryViewModel
import com.readerh.app.ui.ReaderTheme

class MainActivity : FragmentActivity() {
    private val model: LibraryViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ReaderTheme {
                LibraryScreen(model, this, onOpen = { item ->
                    startActivity(Intent(this, ReaderActivity::class.java).putExtra(ReaderActivity.ITEM_ID, item.id))
                }, onSecure = { secure ->
                    if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    setRecentsScreenshotEnabled(!secure)
                })
            }
        }
    }
}
