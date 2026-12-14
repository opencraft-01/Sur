package com.primebox.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.primebox.data.Store
import java.io.File

/** The dedicated profile page the "Profile" row of the profile menu opens: photo, name, and what they unlock. */
@Composable
fun ProfileScreen(onBack: () -> Unit, onOpenAccount: () -> Unit = {}) {
    val account by com.primebox.remote.AccountManager.user.collectAsState()
    var path by remember { mutableStateOf(Store.profilePhoto) }
    var name by remember { mutableStateOf(Store.userName) }
    var saved by remember { mutableStateOf(false) }
    val pick = rememberProfilePhotoPicker(path) { path = it; saved = false }
    val hasPhoto = path.isNotBlank() && File(path).exists()
    val changed = name.trim() != Store.userName

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        MochyTitleBar("Profile", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(168.dp).riseIn(0, 20.dp), contentAlignment = Alignment.BottomEnd) {
                Box(
                    Modifier.fillMaxSize().clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { pick() },
                    contentAlignment = Alignment.Center
                ) {
                    if (hasPhoto) coil.compose.AsyncImage(
                        model = File(path), contentDescription = "Profile photo",
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                    ) else Icon(Icons.Filled.Person, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable { pick() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.CameraAlt, "Change photo", tint = MaterialTheme.colorScheme.onPrimary) }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.riseIn(1, 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { pick() }, shape = RoundedCornerShape(28.dp)) { Text(if (hasPhoto) "Change photo" else "Add photo") }
                OutlinedButton(
                    onClick = {
                        runCatching { File(path).delete() }
                        Store.profilePhoto = ""; path = ""
                    },
                    enabled = hasPhoto, shape = RoundedCornerShape(28.dp)
                ) {
                    Icon(Icons.Filled.Delete, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Remove")
                }
            }
            Spacer(Modifier.height(28.dp))
            Text(
                "Your name", fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
                modifier = Modifier.fillMaxWidth().riseIn(2, 20.dp)
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(40); saved = false },
                singleLine = true, placeholder = { Text("What should we call you?") },
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().riseIn(3, 20.dp)
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { Store.userName = name.trim(); name = Store.userName; saved = true },
                enabled = changed,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().height(56.dp).riseIn(4, 20.dp)
            ) {
                if (saved && !changed) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Spacer(Modifier.size(8.dp)); Text("Saved") }
                else Text("Save name")
            }
            if (Store.isAdmin) {
                Spacer(Modifier.height(24.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth().riseIn(5, 20.dp)
                ) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Security, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Column(Modifier.padding(start = 14.dp)) {
                            Text("Admin", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(
                                "Sources and the developer log are unlocked on this phone.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Surface(
                onClick = onOpenAccount,
                shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().riseIn(6, 20.dp)
            ) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(
                            if (account == null) "Sign in or create an account" else (account?.displayName?.takeIf { it.isNotBlank() } ?: "Your account"),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            account?.email ?: "Optional. The app works fully without one.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "Your photo and name stay on this phone.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(48.dp))
        }
    }
}
