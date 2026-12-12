package com.gyroslash.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import com.gyroslash.mobile.net.ConnectionState
import com.gyroslash.mobile.net.LinkStatus
import com.gyroslash.mobile.net.PhoneConnection
import com.gyroslash.mobile.sensor.MockSensorSource

private enum class AppScreen {
    CONNECT,
    CALIBRATION,
    GAME
}

class MainActivity : ComponentActivity() {
    private lateinit var connection: PhoneConnection

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connection = PhoneConnection(applicationContext, MockSensorSource())
        setContent {
            MaterialTheme {
                GyroslashApp(connection)
            }
        }
    }

    override fun onDestroy() {
        connection.close()
        super.onDestroy()
    }
}

@Composable
private fun GyroslashApp(connection: PhoneConnection) {
    val connectionState by connection.state.collectAsState()
    var screen by rememberSaveable { mutableStateOf(AppScreen.CONNECT) }
    var pcAddress by rememberSaveable { mutableStateOf(connection.lastAddress) }
    val view = LocalView.current

    LaunchedEffect(connectionState.status) {
        when (connectionState.status) {
            LinkStatus.CONNECTED -> if (screen == AppScreen.CONNECT) {
                screen = AppScreen.CALIBRATION
            }
            LinkStatus.IDLE, LinkStatus.LOST -> screen = AppScreen.CONNECT
            LinkStatus.CONNECTING -> Unit
        }
    }

    DisposableEffect(screen) {
        view.keepScreenOn = screen == AppScreen.GAME
        onDispose { view.keepScreenOn = false }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (screen) {
            AppScreen.CONNECT -> ConnectScreen(
                address = pcAddress,
                onAddressChange = { pcAddress = it },
                state = connectionState,
                onConnect = { connection.connect(pcAddress) }
            )
            AppScreen.CALIBRATION -> CalibrationScreen(
                state = connectionState,
                onCalibrate = {
                    if (connection.recenter()) screen = AppScreen.GAME
                },
                onDisconnect = { connection.disconnect() }
            )
            AppScreen.GAME -> GameScreen(
                state = connectionState,
                onRecenter = { connection.recenter() },
                onDisconnect = { connection.disconnect() }
            )
        }
    }
}

@Composable
private fun ConnectScreen(
    address: String,
    onAddressChange: (String) -> Unit,
    state: ConnectionState,
    onConnect: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("GYROSLASH", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(
            value = address,
            onValueChange = onAddressChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("PC IP adresi") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
        Spacer(Modifier.height(16.dp))
        ConnectionStatus(state)
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onConnect,
            enabled = state.status != LinkStatus.CONNECTING &&
                state.status != LinkStatus.CONNECTED,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (state.status == LinkStatus.CONNECTING) "Bağlanıyor..." else "Bağlan")
        }
    }
}

@Composable
private fun CalibrationScreen(
    state: ConnectionState,
    onCalibrate: () -> Unit,
    onDisconnect: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Kalibrasyon", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        Text("Telefonu kılıç gibi ileri doğru tut ve butona bas.")
        Spacer(Modifier.height(24.dp))
        ConnectionStatus(state)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onCalibrate, modifier = Modifier.fillMaxWidth()) {
            Text("Kalibre et ve başla")
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onDisconnect) {
            Text("Bağlantıyı kes")
        }
    }
}

@Composable
private fun GameScreen(
    state: ConnectionState,
    onRecenter: () -> Boolean,
    onDisconnect: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Gyroslash'e bağlı", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        ConnectionStatus(state)
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = { onRecenter() },
            modifier = Modifier.fillMaxWidth().height(96.dp)
        ) {
            Text("YENİDEN ORTALA", fontSize = 20.sp)
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = onDisconnect) {
            Text("Bağlantıyı kes")
        }
    }
}

@Composable
private fun ConnectionStatus(state: ConnectionState) {
    val label = when (state.status) {
        LinkStatus.IDLE -> "Bağlı değil"
        LinkStatus.CONNECTING -> "Bağlanıyor"
        LinkStatus.CONNECTED -> "Bağlandı"
        LinkStatus.LOST -> "Koptu"
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        state.detail?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
    }
}
