package de.local.bareosapp.ui.setup

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareos.core.protocol.DirectorConnection
import de.local.bareos.core.session.AuthMode
import de.local.bareos.core.session.ClientCert
import de.local.bareos.core.session.ServerConfig
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SetupViewModel : ViewModel() {
    val runner = ActionRunner(viewModelScope)

    // Im ViewModel: bleibt erhalten, waehrend die Dateiauswahl offen ist.
    var auth by mutableStateOf(AppGraph.config?.auth ?: AuthMode.PASSWORD)
    var serverName by mutableStateOf(AppGraph.config?.cert?.serverName.orEmpty())
    var files by mutableStateOf(
        AppGraph.config?.cert?.let { mapOf(PemKind.CA to it.caPem, PemKind.CERTIFICATE to it.certPem, PemKind.KEY to it.keyPem) }
            ?.filterValues { it.isNotEmpty() }.orEmpty()
    )
        private set
    var fileError by mutableStateOf<String?>(null)

    fun load(kind: PemKind, context: Context, uri: Uri) {
        fileError = null
        viewModelScope.launchSafe({ fileError = "${kind.title}: ${it.userMessage()}" }) {
            val text = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)!!.use { stream ->
                    val bytes = stream.readNBytes(MAX_PEM_BYTES + 1)
                    require(bytes.size <= MAX_PEM_BYTES) { "Die Datei ist zu groß für eine PEM-Datei" }
                    String(bytes)
                }
            }
            describePem(kind, text)
            files = files + (kind to text)
        }
    }

    fun cert(): ClientCert? = if (files.isEmpty()) null else ClientCert(
        files[PemKind.CERTIFICATE].orEmpty(), files[PemKind.KEY].orEmpty(), files[PemKind.CA].orEmpty(), serverName.trim().ifEmpty { null },
    )

    private suspend fun connect(c: ServerConfig): String = withContext(Dispatchers.IO) {
        DirectorConnection.open(c).use { "${it.security}\n\n${it.directorInfo}" }
    }

    fun test(c: ServerConfig) = runner.start { "Verbindung erfolgreich.\n\n${connect(c)}" }

    fun save(c: ServerConfig) = runner.start {
        AppGraph.store.save(c)
        AppGraph.use(c)
        "Gespeichert."
    }
}

@Composable
fun SetupScreen(onSaved: () -> Unit, onBack: (() -> Unit)?, vm: SetupViewModel = viewModel()) {
    val old = AppGraph.config
    var host by rememberSaveable { mutableStateOf(old?.host.orEmpty()) }
    var port by rememberSaveable { mutableStateOf((old?.port ?: 9101).toString()) }
    var console by rememberSaveable { mutableStateOf(old?.console.orEmpty()) }
    var password by remember { mutableStateOf(old?.password.orEmpty()) }
    var pamUser by rememberSaveable { mutableStateOf(old?.pamUser.orEmpty()) }
    var pamPassword by remember { mutableStateOf(old?.pamPassword.orEmpty()) }
    var saving by remember { mutableStateOf(false) }

    val portNumber = port.toIntOrNull()?.takeIf { it in 1..65535 }
    // "Zertifikat, sonst Passwort" darf auch ohne vollstaendige Dateien gespeichert werden.
    val filesOk = vm.auth != AuthMode.CERTIFICATE || vm.files.size == PemKind.entries.size
    val config = if (host.isNotBlank() && console.isNotBlank() && password.isNotEmpty() && portNumber != null && filesOk) {
        ServerConfig(
            host.trim(), portNumber, console.trim(), password, pamUser.trim().ifEmpty { null }, pamPassword.ifEmpty { null },
            vm.auth, vm.cert(),
        )
    } else null
    val state by vm.runner.state.collectAsStateWithLifecycle()

    Screen("Server einrichten", onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Field("Adresse des Directors", host, { host = it }, KeyboardType.Uri)
            Field("Port", port, { port = it }, KeyboardType.Number)
            Field("Benutzer (Console-Name)", console, { console = it })
            Field("Passwort", password, { password = it }, KeyboardType.Password, secret = true)
            Text("Nur falls am Server PAM-Anmeldung eingerichtet ist:", style = MaterialTheme.typography.bodySmall)
            Field("PAM-Benutzer (optional)", pamUser, { pamUser = it })
            Field("PAM-Passwort (optional)", pamPassword, { pamPassword = it }, KeyboardType.Password, secret = true)
            Choice("Anmeldung", AUTH_LABELS[vm.auth], AUTH_LABELS.values.toList()) { label ->
                vm.auth = AUTH_LABELS.entries.first { it.value == label }.key
            }
            if (vm.auth != AuthMode.PASSWORD) CertificateFields(vm)
            Spacer(Modifier.height(8.dp))
            OutlinedButton({ config?.let { saving = false; vm.test(it) } }, Modifier.fillMaxWidth(), enabled = config != null) { Text("Verbindung testen") }
            Button({ config?.let { saving = true; vm.save(it) } }, Modifier.fillMaxWidth(), enabled = config != null) { Text("Speichern") }
            Text(
                "Die Verbindung ist immer verschlüsselt. Console-Name und Passwort werden auch mit Zertifikat benötigt.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    LaunchedEffect(state) {
        if (saving && state is ActionState.Done) { saving = false; vm.runner.reset(); onSaved() }
    }
    if (!saving) ActionDialog(vm.runner)
}

private const val MAX_PEM_BYTES = 200_000

private val AUTH_LABELS = mapOf(
    AuthMode.PASSWORD to "Nur Passwort",
    AuthMode.CERTIFICATE to "Zertifikat",
    AuthMode.CERTIFICATE_OR_PASSWORD to "Zertifikat, sonst Passwort",
)

@Composable
private fun CertificateFields(vm: SetupViewModel) {
    val context = LocalContext.current.applicationContext
    var picking by rememberSaveable { mutableStateOf<PemKind?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val kind = picking
        if (uri != null && kind != null) vm.load(kind, context, uri)
    }
    PemKind.entries.forEach { kind ->
        val status = vm.files[kind]?.let { runCatching { describePem(kind, it) }.getOrElse { e -> e.message } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(kind.title)
                Text(status ?: "nicht geladen", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton({ picking = kind; picker.launch(arrayOf("*/*")) }) { Text(if (status == null) "Laden" else "Ändern") }
        }
    }
    vm.fileError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    Field("Server-Name im Zertifikat (leer = Adresse)", vm.serverName, { vm.serverName = it })
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, type: KeyboardType = KeyboardType.Ascii, secret: Boolean = false) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
        trailingIcon = if (secret) ({ TextButton({ visible = !visible }) { Text(if (visible) "Verbergen" else "Anzeigen") } }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
        visualTransformation = if (secret && !visible) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}
