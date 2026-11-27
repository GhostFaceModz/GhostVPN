package family.ghost.vpn

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import family.ghost.vpn.ui.GhostViewModel
import family.ghost.vpn.ui.GhostVpnApp

class MainActivity : ComponentActivity() {
    private var inviteLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        inviteLink = intent?.dataString
        setContent {
            val viewModel: GhostViewModel = viewModel()
            LaunchedEffect(inviteLink) {
                val link = inviteLink
                if (link != null && link.startsWith("ghostvpn://")) {
                    viewModel.importText(link)
                }
            }
            GhostVpnApp(viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        inviteLink = intent.dataString
    }
}
