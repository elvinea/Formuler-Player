package uk.elvinea.player

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val vm = ViewModelProvider(this)[AppVm::class.java]
        setContent { App(vm) }
    }

    override fun onStop() {
        super.onStop()
        // Don't keep streaming (and using a connection) when the app is in the background.
        ViewModelProvider(this)[AppVm::class.java].player.pause()
    }
}

@Composable
fun App(vm: AppVm) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Pal.Accent, background = Pal.Bg, surface = Pal.Bg2)) {
        Box(Modifier.fillMaxSize().background(Pal.Bg)) {
            BackHandler(enabled = vm.stack.size > 1) { vm.back() }
            when (val s = vm.stack.lastOrNull() ?: Screen.Login) {
                Screen.Loading -> LoadingScreen(vm)
                Screen.Login -> LoginScreen(vm)
                Screen.Home -> HomeScreen(vm)
                Screen.Live -> LiveScreen(vm)
                Screen.Films -> BrowseScreen(vm, films = true)
                Screen.Series -> BrowseScreen(vm, films = false)
                Screen.Search -> SearchScreen(vm)
                Screen.Settings -> SettingsScreen(vm)
                Screen.Categories -> CategoriesScreen(vm)
                is Screen.FilmDetail -> FilmDetailScreen(vm, s.vod)
                is Screen.SeriesDetail -> SeriesDetailScreen(vm, s.series)
                is Screen.Player -> PlayerScreen(vm, s.item)
            }
        }
    }
}

@Composable
fun LoadingScreen(vm: AppVm) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Txt("Player", size = 46, weight = FontWeight.ExtraBold)
            Spacer(Modifier.height(16.dp))
            Txt(vm.loadingText, size = 20, color = Pal.Muted)
        }
    }
}

@Composable
fun LoginScreen(vm: AppVm) {
    var server by remember { mutableStateOf(vm.store.server) }
    var user by remember { mutableStateOf(vm.store.user) }
    var pass by remember { mutableStateOf(vm.store.pass) }
    var m3u by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    AutoFocus(first)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.width(620.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Txt("Sign in to your server", size = 34, weight = FontWeight.ExtraBold)
            Txt("Enter your Xtream login, or paste your M3U link instead.", size = 18, color = Pal.Muted, maxLines = 2)
            vm.error?.let { Txt(it, size = 18, color = Color(0xFFFF8A80), maxLines = 3) }
            Field("Server URL (e.g. http://example.com:8080)", server, { server = it }, first)
            Field("Username", user, { user = it })
            Field("Password", pass, { pass = it }, password = true)
            Txt("or", size = 16, color = Pal.Muted, modifier = Modifier.padding(start = 4.dp))
            Field("M3U link", m3u, { m3u = it })
            Spacer(Modifier.height(6.dp))
            FocusBox(
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(50), bg = Pal.Card2,
                onClick = {
                    val parsed = if (m3u.isNotBlank()) Xtream.parseM3u(m3u) else null
                    if (parsed != null) vm.connect(parsed.first, parsed.second, parsed.third)
                    else if (server.isNotBlank() && user.isNotBlank()) vm.connect(server, user, pass)
                    else vm.error = "Fill in the server, username and password, or an M3U link."
                }
            ) { f ->
                Txt("Connect", size = 20, weight = FontWeight.ExtraBold, color = if (f) Pal.Dark else Pal.Text,
                    modifier = Modifier.align(Alignment.Center).padding(vertical = 16.dp))
            }
        }
    }
}

@Composable
private fun Field(
    label: String, value: String, onChange: (String) -> Unit,
    focusRequester: FocusRequester? = null, password: Boolean = false,
) {
    val m = Modifier.fillMaxWidth()
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        label = { Txt(label, size = 16, color = Pal.Muted) },
        modifier = if (focusRequester != null) m.focusRequester(focusRequester) else m,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Uri),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Pal.Accent, unfocusedBorderColor = Pal.Card2,
            focusedTextColor = Pal.Text, unfocusedTextColor = Pal.Text, cursorColor = Pal.Accent
        )
    )
}
