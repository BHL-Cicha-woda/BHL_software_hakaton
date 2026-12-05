package pl.krykom

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.krykom.crypto.EcKeys
import pl.krykom.crypto.SoftwareSigner
import pl.krykom.crypto.StaffKeyFile
import pl.krykom.mesh.MessageFactory
import pl.krykom.proto.AlertLevel
import pl.krykom.proto.AlertPayload
import pl.krykom.proto.Codes
import pl.krykom.proto.MeshMessage
import pl.krykom.proto.MsgType
import pl.krykom.proto.OfferPayload
import pl.krykom.proto.Resources
import pl.krykom.proto.Priority
import pl.krykom.proto.RegistryUpdatePayload
import pl.krykom.proto.StatusPayload
import pl.krykom.proto.StatusState
import pl.krykom.proto.utf8Limited

class ProtoCryptoTest {
    private val signer = SoftwareSigner(EcKeys.generate())
    private val factory = MessageFactory()

    @Test fun encodeDecodeRoundTrip() {
        val m = factory.build(signer, MsgType.TEXT, Priority.NORMAL, "Cześć, tu Ania".toByteArray(), lat = 52_229_676, lon = 21_012_229)
        val back = MeshMessage.decode(m.encode())
        assertEquals(m.id, back.id)
        assertEquals(m.sender, back.sender)
        assertEquals(52_229_676, back.lat)
        assertEquals("Cześć, tu Ania", String(back.payload))
        assertArrayEquals(m.signature, back.signature)
        assertTrue(EcKeys.verifyMessage(signer.publicKey, back))
    }

    @Test fun maxPayloadFitsIn240Bytes() {
        val text = utf8Limited("ż".repeat(200), MeshMessage.MAX_PAYLOAD)
        val m = factory.build(signer, MsgType.TEXT, Priority.NORMAL, text)
        assertTrue(m.encode().size <= MeshMessage.MAX_SIZE)
        assertEquals(MeshMessage.MAX_SIZE, m.encode().size) // 118 B payload = 59 × "ż"
    }

    @Test fun hopsAreNotSigned_butPayloadIs() {
        val m = factory.build(signer, MsgType.TEXT, Priority.NORMAL, "abc".toByteArray())
        assertTrue(EcKeys.verifyMessage(signer.publicKey, m.copy(hops = 5)))
        val tampered = MeshMessage.decode(m.encode().also { it[it.size - 66] = 'x'.code.toByte() })
        assertFalse(EcKeys.verifyMessage(signer.publicKey, tampered))
    }

    @Test fun wrongKeyFailsVerification() {
        val other = SoftwareSigner(EcKeys.generate())
        val m = factory.build(signer, MsgType.TEXT, Priority.NORMAL, "abc".toByteArray())
        assertFalse(EcKeys.verifyMessage(other.publicKey, m))
    }

    @Test fun codesFormatAndParse() {
        repeat(50) {
            val code = Codes.fromPublicKey(SoftwareSigner(EcKeys.generate()).publicKey)
            val text = Codes.format(code)
            assertEquals(15, text.length)
            assertEquals(code, Codes.parse(text))
            assertEquals(code, Codes.parse(text.lowercase().replace("-", " ")))
        }
        assertNull(Codes.parse("ABC"))
    }

    @Test fun payloadsRoundTrip() {
        val a = AlertPayload(AlertLevel.ALARM, 10, 1234, 2, "Ewakuacja z ul. Lipowej. Schronienie: Szkoła nr 5")
        assertEquals(a, AlertPayload.decode(a.encode()))
        val s = StatusPayload(MeshMessage.newId(), StatusState.RESPONDED, 2, "Lipowa 3, piętro 2")
        val s2 = StatusPayload.decode(s.encode())
        assertArrayEquals(s.refId, s2.refId); assertEquals(s.address, s2.address); assertEquals(2, s2.response)
        val r = RegistryUpdatePayload(signer.code, 1, signer.publicKey, "Jan Kowalski")
        val r2 = RegistryUpdatePayload.decode(r.encode())
        assertEquals(r.code, r2.code); assertArrayEquals(r.publicKey, r2.publicKey); assertEquals("Jan Kowalski", r2.name)
        val noKey = RegistryUpdatePayload.decode(RegistryUpdatePayload(signer.code, 1, null, "X").encode())
        assertNull(noKey.publicKey)
    }

    @Test fun offerCarriesResourcesNoteAndPosition() {
        val me = SoftwareSigner(EcKeys.generate())
        val long = "Mam 20 l wody i powerbanki, klatka B, 3 piętro – pukać głośno. ".repeat(4)
        val msg = MessageFactory().build(me, MsgType.OFFER, Priority.NORMAL,
            OfferPayload(Resources.WATER or Resources.POWER, long).encode(), lat = 52_229_676, lon = 21_012_229)
        assertTrue(msg.encode().size <= MeshMessage.MAX_SIZE)
        val back = MeshMessage.decode(msg.encode())
        assertTrue(EcKeys.verifyMessage(me.publicKey, back))
        val p = OfferPayload.decode(back.payload)
        assertEquals(listOf(Resources.WATER, Resources.POWER), Resources.list(p.resources))
        assertTrue(long.startsWith(p.note) && p.note.isNotEmpty())
        assertEquals(52_229_676, back.lat); assertEquals(21_012_229, back.lon)
    }

    @Test fun staffKeyFileEncryptDecrypt() {
        val kp = EcKeys.generate()
        val file = StaffKeyFile.encrypt(EcKeys.rawPublic(kp.public), kp.private.encoded, "1234")
        assertNull(StaffKeyFile.decrypt(file, "0000"))
        val dec = StaffKeyFile.decrypt(file, "1234")
        assertNotNull(dec)
        val staff = dec!!.signer()
        val m = factory.build(staff, MsgType.ALERT, Priority.ALERT, AlertPayload(2, 10, 1, 1, "Test").encode())
        assertTrue(EcKeys.verifyMessage(EcKeys.rawPublic(kp.public), m))
    }
}
