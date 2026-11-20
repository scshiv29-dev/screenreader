package com.readerh.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.readerh.app.core.LibraryKind
import com.readerh.app.reader.ReaderScreen
import com.readerh.app.reader.ReaderViewModel
import com.readerh.app.ui.ReaderTheme

class ReaderActivity : FragmentActivity() {
    private val model: ReaderViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val id = intent.getStringExtra(ITEM_ID)
        if (id == null) { finish(); return }
        model.open(id)
        setContent {
            val document by model.document.collectAsStateWithLifecycle()
            val error by model.error.collectAsStateWithLifecycle()
            val unlocked by model.app.privateAccess.unlocked.collectAsStateWithLifecycle()
            val private = document?.item?.library == LibraryKind.PRIVATE.name
            SideEffect {
                if (private) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                setRecentsScreenshotEnabled(!private)
            }
            if (private && !unlocked) {
                LaunchedEffect(Unit) { finish() }
            } else if (document != null) ReaderScreen(document!!, model, onExit = ::finish)
            else ReaderTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (error == null) { CircularProgressIndicator(); Spacer(Modifier.height(20.dp)); Text("Preparing your document…") }
                        else { Text("Couldn't open this document", style = MaterialTheme.typography.headlineSmall); Spacer(Modifier.height(16.dp)); Text(error!!); Spacer(Modifier.height(24.dp)); Button(onClick = ::finish) { Text("Back to library") } }
                    }
                }
            }
        }
    }
    companion object { const val ITEM_ID = "item_id" }
}
