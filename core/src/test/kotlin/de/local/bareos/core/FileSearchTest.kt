package de.local.bareos.core

import de.local.bareos.core.api.*
import kotlin.test.*

class FileSearchTest {
    @Test fun plainTextMeansContains() {
        val m = FileMatcher("report")
        assertTrue(m.matches("/home/a/Annual-Report.docx"))
        assertFalse(m.matches("/home/report/x.txt"))   // nur der Dateiname zaehlt
    }

    @Test fun wildcards() {
        assertTrue(FileMatcher("*.docx").matches("/a/b/x.DOCX"))
        assertFalse(FileMatcher("*.docx").matches("/a/b/x.docx.bak"))
        assertTrue(FileMatcher("f00?").matches("/srv/f001"))
        assertFalse(FileMatcher("f00?").matches("/srv/f0011"))
        assertTrue(FileMatcher("a.b").matches("/x/a.b"))
        assertFalse(FileMatcher("a.b").matches("/x/axb"))   // Punkt ist kein Platzhalter
    }

    @Test fun slashMatchesWholePath() {
        assertTrue(FileMatcher("/etc/*.conf").matches("/etc/foo.conf"))
        assertFalse(FileMatcher("/etc/*.conf").matches("/opt/etc/foo.conf2"))
        assertTrue(FileMatcher("*/etc/*").matches("/opt/etc/foo"))
    }

    @Test fun emptyMatchesAll() {
        assertTrue(FileMatcher("  ").isEmpty)
        assertTrue(FileMatcher("").matches("/x"))
    }

    @Test fun hitSplitsPath() {
        val h = FileHit("/etc/ssh/sshd_config", 7)
        assertEquals("sshd_config", h.name); assertEquals("/etc/ssh/", h.dir)
    }

    @Test fun parsesFileset() {
        val c = parseFileset("""
FileSet {
  Name = "SelfTest"
  Description = "ein Test"
  Include {
    Options {
      Signature = "XXH128"
      Wildcard = "*.tmp"
      Exclude = yes
    }
    File = "/usr/sbin"
    File = "/home/my dir"
    Plugin = "python:module=x"
  }
  Exclude {
    File = "/proc"
  }
}
""")
        assertEquals("ein Test", c.description)
        assertEquals(listOf("/usr/sbin", "/home/my dir", "python:module=x"), c.includedPaths.map { it.value })
        assertEquals(listOf("File", "File", "Plugin"), c.includedPaths.map { it.kind })
        assertEquals(listOf("/proc"), c.excludedPaths.map { it.value })
        assertEquals(listOf("Signature = \"XXH128\"", "Wildcard = \"*.tmp\"", "Exclude = yes"), c.includes[0].options[0].settings)
    }

    @Test fun detectsIncludeLists() {
        assertEquals(ListFile(false, "/etc/bareos/liste.conf"), FilesetEntry("File", "</etc/bareos/liste.conf").listFile)
        assertEquals(ListFile(true, "/etc/liste"), FilesetEntry("File", "\\\\</etc/liste").listFile)
        assertEquals(ListFile(true, "/etc/liste"), FilesetEntry("File", "\\</etc/liste").listFile)
        assertNull(FilesetEntry("File", "/etc").listFile)
        assertNull(FilesetEntry("Plugin", "<x").listFile)
    }

    @Test fun readsEscapedShowOutput() {
        val c = parseFileset("""
FileSet {
  Name = "X"
  Include {
    File = "\</etc/bareos/liste.txt"
    File = "\\\</etc/client-liste.txt"
    File = "|echo /etc"
    File = "/srv"
  }
}
""")
        val l = c.includedPaths.map { it.listFile }
        assertEquals(ListFile(false, "/etc/bareos/liste.txt"), l[0])
        assertEquals(ListFile(true, "/etc/client-liste.txt"), l[1])
        assertEquals(ListFile(false, "echo /etc", program = true), l[2])
        assertNull(l[3])
    }
}
