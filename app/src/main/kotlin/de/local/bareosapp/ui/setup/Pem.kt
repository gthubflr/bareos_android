package de.local.bareosapp.ui.setup

import de.local.bareos.core.protocol.commonName
import de.local.bareos.core.protocol.parseCertificates
import de.local.bareos.core.protocol.parsePrivateKey
import java.text.SimpleDateFormat
import java.util.Locale

enum class PemKind(val title: String) {
    CA("CA-Zertifikat"), CERTIFICATE("Client-Zertifikat"), KEY("Privater Schlüssel"),
}

/** Prueft eine geladene Datei und beschreibt ihren Inhalt; wirft mit verstaendlicher Meldung. */
fun describePem(kind: PemKind, text: String): String = when (kind) {
    PemKind.KEY -> "Schlüssel geladen (${parsePrivateKey(text).algorithm})"
    else -> parseCertificates(text).first().let {
        "${commonName(it) ?: "ohne Namen"} · gültig bis ${SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(it.notAfter)}"
    }
}
