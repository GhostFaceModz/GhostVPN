package family.ghost.vpn

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import family.ghost.vpn.ui.GhostViewModel
import family.ghost.vpn.ui.GhostVpnApp

class MainActivity : FragmentActivity() {
    private var inviteLink by mutableStateOf<String?>(null)
    private var toggleRequest by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent, fresh = savedInstanceState == null)
        setContent {
            val viewModel: GhostViewModel = viewModel()
            LaunchedEffect(inviteLink) {
                val link = inviteLink
                if (link != null && (link.startsWith("ghostvpn://") || link.startsWith("https://"))) viewModel.importText(link)
            }
            GhostVpnApp(viewModel, toggleRequest)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent, fresh = true)
    }

    private fun handle(intent: Intent?, fresh: Boolean) {
        inviteLink = intent?.dataString
        // The widget and the quick-settings tile open the app with a toggle request.
        if (fresh && intent?.getStringExtra("ghost_action") == "toggle") toggleRequest += 1
    }
}
