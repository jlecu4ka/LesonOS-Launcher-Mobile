package com.lesonos.launcher.engine

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Writes standard Minecraft binary NBT servers.dat with acceptTextures = 1
 * so LesonPack and server resource packs are auto-accepted on join.
 */
object ServersDatWriter {

    data class ServerEntry(
        val name: String,
        val ip: String,
        val acceptTextures: Byte = 1
    )

    val defaultEntries = listOf(
        ServerEntry(name = "LesonOS-MC (RU)", ip = "leson-os.online", acceptTextures = 1),
        ServerEntry(name = "LesonOS-MC (Global)", ip = "eu.leson-os.online", acceptTextures = 1)
    )

    fun buildBytes(entries: List<ServerEntry> = defaultEntries): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            // Root TAG_Compound (id=10), empty name
            out.writeByte(10)
            writeNbtString(out, "")

            // TAG_List (id=9) named "servers", element type TAG_Compound (10)
            out.writeByte(9)
            writeNbtString(out, "servers")
            out.writeByte(10)
            out.writeInt(entries.size)

            for (entry in entries) {
                // TAG_String "name"
                out.writeByte(8)
                writeNbtString(out, "name")
                writeNbtString(out, entry.name)

                // TAG_String "ip"
                out.writeByte(8)
                writeNbtString(out, "ip")
                writeNbtString(out, entry.ip)

                // TAG_Byte "acceptTextures" = 1 (Enabled)
                out.writeByte(1)
                writeNbtString(out, "acceptTextures")
                out.writeByte(entry.acceptTextures.toInt())

                // TAG_End for compound element
                out.writeByte(0)
            }

            // TAG_End for root compound
            out.writeByte(0)
        }
        return baos.toByteArray()
    }

    fun writeTo(instanceDir: File, entries: List<ServerEntry> = defaultEntries): File {
        if (!instanceDir.exists()) instanceDir.mkdirs()
        val file = File(instanceDir, "servers.dat")
        file.writeBytes(buildBytes(entries))
        return file
    }

    private fun writeNbtString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.writeShort(bytes.size)
        out.write(bytes)
    }
}
