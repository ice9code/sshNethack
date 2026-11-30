package com.sshnethack.ssh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TofuHostKeyStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `TOFU store reports Unknown first, Trusted after approval, and Mismatch on key change`() {
        val file = tempFolder.newFile("known_hosts.json")
        file.delete() // start non-existent
        val store = TofuHostKeyStore(file)

        val key1 = "ssh-ed25519-mock-public-key-bytes-1".toByteArray(Charsets.UTF_8)
        val key2 = "ssh-ed25519-mock-public-key-bytes-2".toByteArray(Charsets.UTF_8)

        val initial = store.checkKey("alt.org", 22, "ssh-ed25519", key1)
        assertTrue(initial is TofuHostKeyStore.KeyStatus.Unknown)
        val unknown = initial as TofuHostKeyStore.KeyStatus.Unknown
        assertTrue(unknown.fingerprint.startsWith("SHA256:"))

        store.trustKey(unknown.entryKey, unknown.fingerprint)

        val second = store.checkKey("ALT.ORG", 22, "ssh-ed25519", key1)
        assertEquals(TofuHostKeyStore.KeyStatus.Trusted, second)

        val changed = store.checkKey("alt.org", 22, "ssh-ed25519", key2)
        assertTrue(changed is TofuHostKeyStore.KeyStatus.Mismatch)
    }
}
