package de.local.bareos.core

import de.local.bareos.core.api.*
import de.local.bareos.core.session.DirectorSession
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class ResourcesTest {
    private val log = mutableListOf<String>()
    private fun session(answer: (String) -> String) = DirectorSession {
        FakeConnection { cmd -> if (cmd.startsWith(".api")) "" else { log += cmd; answer(cmd) } }
    }

    @Test fun changerCommandsMatchWebui() = runBlocking {
        val api = ResourcesApi(session { "OK" })
        listOf(
            ChangerOp.Mount(3, 0), ChangerOp.Unmount(1), ChangerOp.Release(0),
            ChangerOp.Label("Full", 0, "1-3", false), ChangerOp.Label("Full", 1, null, true),
            ChangerOp.Import("5", "6"), ChangerOp.Import(null, null), ChangerOp.Export("1,2"),
            ChangerOp.Move("1", "9"), ChangerOp.UpdateSlots,
        ).forEach { api.changer("Tape lib", it) }
        assertEquals(
            listOf(
                "mount storage=\"Tape lib\" slot=3 drive=0",
                "unmount storage=\"Tape lib\" drive=1",
                "release storage=\"Tape lib\" drive=0",
                "label storage=\"Tape lib\" pool=\"Full\" drive=\"0\" barcodes slots=1-3 yes",
                "label storage=\"Tape lib\" pool=\"Full\" drive=\"1\" barcodes encrypt yes",
                "import storage=\"Tape lib\" srcslots=5 dstslots=6",
                "import storage=\"Tape lib\"",
                "export storage=\"Tape lib\" srcslots=1,2",
                "move storage=\"Tape lib\" srcslots=1 dstslots=9",
                "update slots storage=\"Tape lib\"",
            ), log,
        )
    }

    @Test fun slotListsCannotInjectArguments() = runBlocking<Unit> {
        val api = ResourcesApi(session { "OK" })
        assertFailsWith<IllegalArgumentException> { api.changer("s", ChangerOp.Export("1 yes")) }
        assertFailsWith<IllegalArgumentException> { api.changer("s", ChangerOp.Move("1", "")) }
        assertTrue(log.isEmpty())
    }

    @Test fun slotsFromDirectorAnswer() = runBlocking {
        val api = ResourcesApi(session {
            """{"result":{"contents":[{"type":"drive","slotnr":0,"content":"full","loaded":2,"volname":"A02"},
               {"type":"slot","slotnr":1,"content":"full","mr_volname":"A01","mr_volstatus":"Append","pr_name":"Full"},
               {"type":"import_slot","slotnr":9,"content":"empty"}]}}"""
        })
        val slots = api.slots("lib")
        assertEquals(listOf("drive", "slot", "import_slot"), slots.map { it.type })
        assertEquals("A02", slots[0].volume); assertEquals(2, slots[0].loaded)
        assertEquals("Append", slots[1].status); assertFalse(slots[2].full)
        assertEquals("status storage=\"lib\" slots", log.single())
    }

    @Test fun volumeDetailIsAnObject() = runBlocking {
        val api = ResourcesApi(session { """{"result":{"volume":{"volumename":"Full-0001","volbytes":"5","enabled":"1"}}}""" })
        assertEquals(5L, api.volume("Full-0001")!!.bytes)
    }

    @Test fun squarifyIsProportionalWithoutOverlap() {
        val values = listOf(50L, 25L, 15L, 10L, 0L)
        val rects = squarify(values, 200f, 100f)
        assertEquals(values.size, rects.size)
        assertNull(rects[4])
        val total = values.sum().toFloat()
        values.dropLast(1).forEachIndexed { i, v ->
            val r = rects[i]!!
            assertEquals(v / total * 20000f, r.w * r.h, 200f)
            assertTrue(r.x >= -0.01f && r.y >= -0.01f && r.x + r.w <= 200.01f && r.y + r.h <= 100.01f)
        }
        val boxes = rects.filterNotNull()
        for (i in boxes.indices) for (j in i + 1 until boxes.size) {
            val a = boxes[i]; val b = boxes[j]
            val overlapW = minOf(a.x + a.w, b.x + b.w) - maxOf(a.x, b.x)
            val overlapH = minOf(a.y + a.h, b.y + b.h) - maxOf(a.y, b.y)
            assertFalse(overlapW > 0.01f && overlapH > 0.01f, "$a $b")
        }
        assertTrue(squarify(emptyList(), 10f, 10f).isEmpty())
        assertEquals(listOf(null, null), squarify(listOf(0L, 0L), 10f, 10f))
    }

    @Test fun summaryLikeWebui() {
        fun job(name: String, client: String, status: Char, level: String, bytes: Long) =
            Job(1, name, client, "B", level, status, null, null, bytes, 2, 0)
        val a = summarize(listOf(job("a", "c1", 'T', "F", 10), job("a", "c1", 'f', "I", 5), job("b", "c2", 'E', "D", 1), job("b", "c2", 'W', "F", 1)))
        assertEquals(4, a.jobs); assertEquals(17L, a.bytes); assertEquals(8L, a.files)
        assertEquals(2, a.byStatus["Fehler"]); assertEquals(1, a.byStatus["Erfolgreich"]); assertEquals(1, a.byStatus["Warnung"])
        assertEquals(2, a.byLevel["Full"])
        assertEquals(listOf("c1" to 15L, "c2" to 2L), a.bytesPerClient)
        assertEquals(listOf("a", "b"), a.perJob.map { it.name })
        assertEquals(15L, a.perJob[0].bytes); assertEquals(4L, a.perJob[0].files)
    }
}
