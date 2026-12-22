package de.local.bareos.core.api

import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.DirectorSession
import kotlinx.serialization.json.*

data class ClientInfo(val name: String, val enabled: Boolean, val uname: String)
data class Named(val name: String, val enabled: Boolean)
data class ScheduleInfo(val name: String, val enabled: Boolean, val runs: List<String>)
data class Fileset(val id: Long, val name: String, val created: String, val text: String)
data class PoolInfo(val name: String, val type: String, val volumes: Long, val maxVolumes: Long, val retentionSeconds: Long)
data class Volume(
    val name: String, val pool: String, val status: String, val bytes: Long, val jobs: Long, val lastWritten: String,
    val mediaType: String, val slot: Long, val inChanger: Boolean, val retentionSeconds: Long, val enabled: Boolean,
)
data class StorageInfo(val name: String, val autochanger: Boolean, val enabled: Boolean)
data class Slot(val type: String, val number: Int, val full: Boolean, val volume: String, val loaded: Int, val status: String, val pool: String)

enum class EnableKind(val keyword: String) { CLIENT("client"), JOB("job"), SCHEDULE("schedule") }

sealed interface ChangerOp {
    data class Mount(val slot: Int, val drive: Int) : ChangerOp
    data class Unmount(val drive: Int) : ChangerOp
    data class Release(val drive: Int) : ChangerOp
    data class Label(val pool: String, val drive: Int, val slots: String?, val encrypt: Boolean) : ChangerOp
    data class Import(val source: String?, val target: String?) : ChangerOp
    data class Export(val slots: String) : ChangerOp
    data class Move(val source: String, val target: String) : ChangerOp
    data object UpdateSlots : ChangerOp
}

private val SLOTS = Regex("""\d+([,-]\d+)*""")
private fun slotList(value: String): String = value.also { require(SLOTS.matches(it)) { "Slots bitte als 1,2 oder 3-5 angeben" } }

class ResourcesApi(private val session: DirectorSession) {

    /** Zusatzangaben: fehlt das Recht dafuer, bleibt die Liste trotzdem nutzbar. */
    private suspend fun optional(command: String): kotlinx.serialization.json.JsonObject = try {
        session.query(command)
    } catch (e: BareosError.AccessDenied) {
        JsonObject(emptyMap())
    } catch (e: BareosError.CommandFailed) {
        JsonObject(emptyMap())
    }

    suspend fun clients(): List<ClientInfo> {
        val names = session.query(".clients").list("clients")
        val details = optional("llist clients").list("clients").associate { it.text("name") to it.text("uname") }
        return names.map { ClientInfo(it.text("name"), it.bool("enabled"), details[it.text("name")].orEmpty()) }
    }

    suspend fun clientStatus(name: String): String = session.text("status client=${quote(name)}")

    suspend fun schedules(): List<ScheduleInfo> {
        val names = session.query(".schedule").list("schedules")
        val shown = optional("show schedule").obj("schedules")
        return names.map { entry ->
            val name = entry.text("name")
            val runs = (shown?.obj(name)?.get("run") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }
            ScheduleInfo(name, entry.bool("enabled"), runs.orEmpty())
        }
    }

    suspend fun scheduleStatus(name: String): String = session.text("status scheduler schedule=${quote(name)}")

    suspend fun jobResources(): List<Named> =
        session.query(".jobs").list("jobs").map { Named(it.text("name"), it.bool("enabled")) }

    suspend fun setEnabled(kind: EnableKind, name: String, enabled: Boolean) {
        session.mutateJson("${if (enabled) "enable" else "disable"} ${kind.keyword}=${quote(name)} yes")
    }

    /** Aktuelle Konfiguration: Include-/Exclude-Pfade eines FileSets. */
    suspend fun filesetConfig(name: String): FilesetConfig = parseFileset(session.text("show fileset=${quote(name)}"))

    suspend fun filesetNames(): List<String> = session.query(".filesets").names("filesets")

    suspend fun filesets(): List<Fileset> = session.query("list filesets").list("filesets")
        .map { Fileset(it.long("filesetid"), it.text("fileset"), it.text("createtime"), it.text("filesettext").trim()) }
        .sortedWith(compareBy<Fileset> { it.name }.thenByDescending { it.id })

    suspend fun pools(): List<PoolInfo> = session.query("llist pools").list("pools")
        .map { PoolInfo(it.text("name"), it.text("pooltype"), it.long("numvols"), it.long("maxvols"), it.long("volretention")) }

    private fun JsonObject.toVolume(pool: String?) = Volume(
        text("volumename"), str("pool") ?: pool.orEmpty(), text("volstatus"), long("volbytes"), long("voljobs"), text("lastwritten"),
        text("mediatype"), long("slot"), bool("inchanger", false), long("volretention"), bool("enabled"),
    )

    suspend fun volumes(pool: String?): List<Volume> {
        val command = if (pool == null) "llist volumes all" else "llist media pool=${quote(pool)}"
        return session.query(command).list("volumes").map { it.toVolume(pool) }.sortedBy { it.name }
    }

    suspend fun volume(name: String): Volume? {
        val result = session.query("llist volume=${quote(name)}")
        val v = result.obj("volume") ?: result.list("volumes").firstOrNull() ?: return null
        return v.toVolume(null)
    }

    suspend fun volumeJobs(name: String): List<Job> =
        session.query("llist jobs volume=${quote(name)}").list("jobs").map { it.toJob() }.sortedByDescending { it.id }

    suspend fun storages(): List<StorageInfo> {
        val enabled = optional(".storage").list("storages").associate { it.text("name") to it.bool("enabled") }
        return session.query("list storages").list("storages")
            .map { StorageInfo(it.text("name"), it.bool("autochanger", false), enabled[it.text("name")] ?: true) }
    }

    suspend fun poolNames(): List<String> = session.query(".pools").names("pools")

    suspend fun storageStatus(name: String): String = session.text("status storage=${quote(name)}")

    suspend fun slots(storage: String): List<Slot> =
        session.query("status storage=${quote(storage)} slots").list("contents").map {
            Slot(
                it.text("type"), it.long("slotnr").toInt(), it.text("content") == "full",
                it.str("mr_volname") ?: it.text("volname"), it.long("loaded").toInt(), it.text("mr_volstatus"), it.text("pr_name"),
            )
        }

    /** Autochanger-Befehl; liefert die Textantwort des Directors. */
    suspend fun changer(storage: String, op: ChangerOp): String {
        val s = "storage=${quote(storage)}"
        val command = when (op) {
            is ChangerOp.Mount -> "mount $s slot=${op.slot} drive=${op.drive}"
            is ChangerOp.Unmount -> "unmount $s drive=${op.drive}"
            is ChangerOp.Release -> "release $s drive=${op.drive}"
            is ChangerOp.Label -> "label $s pool=${quote(op.pool)} drive=\"${op.drive}\" barcodes" +
                (if (op.encrypt) " encrypt" else "") + (op.slots?.let { " slots=${slotList(it)}" } ?: "") + " yes"
            is ChangerOp.Import -> "import $s" + (op.source?.let { " srcslots=${slotList(it)}" } ?: "") +
                (op.target?.let { " dstslots=${slotList(it)}" } ?: "")
            is ChangerOp.Export -> "export $s srcslots=${slotList(op.slots)}"
            is ChangerOp.Move -> "move $s srcslots=${slotList(op.source)} dstslots=${slotList(op.target)}"
            ChangerOp.UpdateSlots -> "update slots $s"
        }
        return session.mutate(command)
    }

    suspend fun directorStatus(): String = session.text("status director")

    suspend fun messages(limit: Int = 100, offset: Int = 0): List<LogLine> =
        session.query("list log limit=$limit offset=$offset reverse").list("log")
            .map { LogLine(it.text("time"), it.text("logtext").trimEnd()) }

    suspend fun subscriptions(): String = session.text("status subscriptions")
}
