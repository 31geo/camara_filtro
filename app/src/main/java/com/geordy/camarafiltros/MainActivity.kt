package com.geordy.camarafiltros

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.geordy.camarafiltros.ui.screen.CameraScreen
import com.geordy.camarafiltros.ui.screen.WelcomeScreen
import com.geordy.camarafiltros.ui.theme.CamaraFiltrosAppTheme

/**
 * Activity principal de la aplicación.
 * Gestiona el permiso de cámara y muestra la pantalla correspondiente.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CamaraFiltrosAppTheme {
                CameraApp()
            }
        }
    }
}

/**
 * Composable raíz de la aplicación.
 * Flujo: Bienvenida → Permiso de cámara → Pantalla de cámara con filtros.
 */
@Composable
fun CameraApp() {
    val context = LocalContext.current

    // Estado de navegación: rememberSaveable sobrevive rotaciones de pantalla
    var showWelcome by rememberSaveable { mutableStateOf(true) }

    // Estado del permiso de cámara (sobrevive rotaciones)
    var hasCameraPermission by rememberSaveable {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    // Launcher para solicitar el permiso de cámara
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    when {
        showWelcome -> {
            // Pantalla de bienvenida
            WelcomeScreen(
                onContinue = {
                    showWelcome = false
                    // Al continuar, solicitar el permiso si no lo tiene
                    if (!hasCameraPermission) {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                }
            )
        }
        hasCameraPermission -> {
            // Permiso concedido: mostrar la pantalla de cámara con filtros
            CameraScreen()
        }
        else -> {
            // Permiso no concedido: mostrar pantalla de solicitud
            PermissionRequest(
                onRequestPermission = {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            )
        }
    }
}

/**
 * Pantalla que se muestra cuando el permiso de cámara no ha sido concedido.
 * Incluye una explicación y un botón para solicitar el permiso manualmente.
 */
@Composable
fun PermissionRequest(onRequestPermission: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Permiso de Cámara Requerido",
            fontSize = 22.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Esta aplicación necesita acceso a la cámara para mostrar " +
                    "la vista previa y aplicar filtros visuales en tiempo real.",
            fontSize = 16.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onRequestPermission) {
            Text("Conceder Permiso")
        }
    }
}