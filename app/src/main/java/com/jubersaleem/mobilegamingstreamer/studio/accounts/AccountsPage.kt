package com.jubersaleem.mobilegamingstreamer.studio.accounts

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.jubersaleem.mobilegamingstreamer.*

/** Account metadata only: tokens and passwords never enter the view state. */
data class ArcstreamAccountUi(val id: String, val name: String, val status: String, val linked: Boolean, val busy: Boolean)

@Composable
fun ArcstreamAccountsPage(accounts: List<ArcstreamAccountUi>, onBack: () -> Unit,
    onSignIn: (String) -> Unit, onDisconnect: (String) -> Unit) {
    ArcstreamPage("Accounts", onBack) {
        accounts.forEach { account ->
            ArcstreamCard {
                Text(account.name, color = ArcstreamDesign.text)
                Text(account.status, color = ArcstreamDesign.muted)
                ArcstreamAction(if (account.linked) "Disconnect" else "Sign in", enabled = !account.busy, onClick = {
                    if (account.linked) onDisconnect(account.id) else onSignIn(account.id)
                })
            }
        }
        if (accounts.isEmpty()) Text("No account providers available.", color = ArcstreamDesign.muted)
    }
}
