package io.nekohasekai.sagernet.fmt.v2ray;

import com.esotericsoftware.kryo.io.ByteBufferInput;
import com.esotericsoftware.kryo.io.ByteBufferOutput;
import java.io.ByteArrayOutputStream;
import io.nekohasekai.sagernet.fmt.KryoConverters;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic, non-connectable fixtures in the NekoBox 1.4.2 and older nemubox layouts. */
public class NekoBoxV4ProfileCompatibilityTest {
    private static byte[] fixture(int version, String transport, boolean tls, boolean reality,
                                  int encoding, boolean mux) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ByteBufferOutput out = new ByteBufferOutput(bytes);
        out.writeInt(version);
        out.writeString("fixture.invalid");
        out.writeInt(443);
        out.writeString("00000000-0000-4000-8000-000000000000");
        out.writeString(reality ? "xtls-rprx-vision" : "");
        if (version >= 5 && version <= 13) out.writeString("none");
        out.writeInt(-1);
        out.writeString(transport);
        switch (transport) {
            case "ws":
                out.writeString("host.invalid");
                out.writeString("/fixture");
                out.writeInt(64);
                out.writeString("early-data");
                break;
            case "http":
            case "httpupgrade":
                out.writeString("host.invalid");
                out.writeString("/fixture");
                break;
            case "grpc":
                out.writeString("/fixture");
                break;
        }
        out.writeString(tls ? "tls" : "none");
        if (tls) {
            out.writeString("sni.invalid");
            out.writeString("h2");
            out.writeString("");
            out.writeBoolean(false);
            out.writeString("chrome");
            if (version <= 4 || version >= 12) {
                out.writeString(reality ? "synthetic-key" : "");
                out.writeString(reality ? "abcd" : "");
            }
        }
        out.writeBoolean(false);
        out.writeString("");
        if (version >= 11 && version <= 14) out.writeString("");
        out.writeInt(encoding);
        out.writeBoolean(mux);
        out.writeBoolean(false);
        out.writeInt(0);
        out.writeInt(1);
        if (version >= 7 && version <= 14) {
            out.writeInt(0); out.writeInt(4); out.writeInt(4);
            if (version >= 8) { out.writeBoolean(false); out.writeInt(100); out.writeInt(100); }
            if (version >= 13) out.writeInt(-1);
        }
        out.writeInt(1);
        out.writeString("synthetic-node");
        out.writeString("");
        out.writeString("");
        out.flush();
        out.close();
        return bytes.toByteArray();
    }

    private static void expectFields(VMessBean b, String transport, boolean tls, boolean reality,
                                     int encoding, boolean mux) {
        assertTrue(b.isVLESS());
        assertEquals("00000000-0000-4000-8000-000000000000", b.uuid);
        assertEquals("fixture.invalid", b.serverAddress);
        assertEquals(Integer.valueOf(443), b.serverPort);
        assertEquals(transport, b.type);
        assertEquals(tls ? "tls" : "none", b.security);
        assertEquals("synthetic-node", b.name);
        assertEquals("", b.customOutboundJson);
        assertEquals("", b.customConfigJson);
        assertEquals(Integer.valueOf(encoding), b.packetEncoding);
        assertEquals(Boolean.valueOf(mux), b.enableMux);
        assertEquals(Integer.valueOf(1), b.muxConcurrency);
        assertEquals(Boolean.FALSE, b.enableECH);
        if (tls) {
            assertEquals("sni.invalid", b.sni);
            assertEquals("h2", b.alpn);
            assertEquals("chrome", b.utlsFingerprint);
            assertEquals(reality ? "synthetic-key" : "", b.realityPubKey);
            assertEquals(reality ? "abcd" : "", b.realityShortId);
        }
        if (transport.equals("http") || transport.equals("ws") || transport.equals("httpupgrade")) {
            assertEquals("host.invalid", b.host);
        }
        if (!transport.equals("tcp") && !transport.equals("quic")) assertEquals("/fixture", b.path);
        if (transport.equals("ws")) {
            assertEquals(Integer.valueOf(64), b.wsMaxEarlyData);
            assertEquals("early-data", b.earlyDataHeaderName);
        }
    }

    @Test public void v4PlainAndTlsAllTransportsKeepFollowingFields() {
        for (String transport : new String[]{"tcp", "ws", "http", "httpupgrade", "grpc", "quic"})
            for (boolean tls : new boolean[]{false, true})
                for (int encoding = 0; encoding <= 2; encoding++)
                    for (boolean mux : new boolean[]{false, true}) {
                        VMessBean restored = KryoConverters.deserialize(new VMessBean(),
                            fixture(4, transport, tls, false, encoding, mux));
                        expectFields(restored, transport, tls, false, encoding, mux);
                    }
    }

    @Test public void v4RealityKeysAndEncodingSurviveCurrentFormatRoundTrip() {
        VMessBean restored = KryoConverters.deserialize(new VMessBean(),
            fixture(4, "tcp", true, true, 2, false));
        expectFields(restored, "tcp", true, true, 2, false);
        byte[] current = KryoConverters.serialize(restored);
        try (ByteBufferInput input = new ByteBufferInput(current)) {
            assertEquals(15, input.readInt());
        }
        VMessBean next = KryoConverters.deserialize(new VMessBean(), current);
        expectFields(next, "tcp", true, true, 2, false);
        assertEquals("xtls-rprx-vision", next.encryption);
    }

    @Test public void olderNemuTlsWithoutRealityFieldsStillReadsCorrectly() {
        VMessBean restored = KryoConverters.deserialize(new VMessBean(),
            fixture(11, "httpupgrade", true, false, 2, false));
        expectFields(restored, "httpupgrade", true, false, 2, false);
    }

    @Test public void nemuV14RealityAndV15RoundTripStillReadCorrectly() {
        VMessBean restored = KryoConverters.deserialize(new VMessBean(),
            fixture(14, "tcp", true, true, 1, true));
        expectFields(restored, "tcp", true, true, 1, true);
        VMessBean current = KryoConverters.deserialize(new VMessBean(), KryoConverters.serialize(restored));
        expectFields(current, "tcp", true, true, 1, true);
    }
}
