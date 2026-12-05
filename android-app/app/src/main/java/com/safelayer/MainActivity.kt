package com.safelayer

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.safelayer.ui.SafeLayer
import com.safelayer.ui.SafetyViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: SafetyViewModel by viewModels()
    private val screening = mutableStateOf(false)
    private val sharedLink = mutableStateOf("")
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { updateRole() }
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { updateRole() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        receiveShare(intent)
        setContent { SafeLayer(viewModel, screening.value, sharedLink.value, ::requestScreening, ::requestPermissions) }
    }

    override fun onResume() {
        super.onResume()
        updateRole()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveShare(intent)
    }

    private fun receiveShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            sharedLink.value = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().take(2048)
        }
    }

    private fun updateRole() {
        screening.value = getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
    }

    private fun requestScreening() {
        val manager = getSystemService(RoleManager::class.java)
        if (manager?.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) != true) {
            viewModel.notify("Call screening is unavailable on this device.")
        } else if (manager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
            viewModel.notify("Android call screening is already enabled.")
        } else roleLauncher.launch(manager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
    }

    private fun requestPermissions(contacts: Boolean) {
        val names = mutableListOf<String>()
        if (contacts) names.add(Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= 33) names.add(Manifest.permission.POST_NOTIFICATIONS)
        if (names.isNotEmpty()) permissions.launch(names.toTypedArray())
    }
}
