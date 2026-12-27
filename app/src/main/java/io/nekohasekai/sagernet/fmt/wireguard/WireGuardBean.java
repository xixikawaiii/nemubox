package io.nekohasekai.sagernet.fmt.wireguard;

import androidx.annotation.NonNull;

import com.esotericsoftware.kryo.io.ByteBufferInput;
import com.esotericsoftware.kryo.io.ByteBufferOutput;

import org.jetbrains.annotations.NotNull;


import io.nekohasekai.sagernet.fmt.AbstractBean;
import io.nekohasekai.sagernet.fmt.KryoConverters;

public class WireGuardBean extends AbstractBean {

    public String localAddress;
    public String privateKey;
    public String peerPublicKey;
    public String peerPreSharedKey;
    public Integer mtu;
    public String reserved;

    // Read-only rejection marker for a previously saved unsupported node.
    public transient boolean unsupportedStoredFormat;

    @Override
    public void initializeDefaultValues() {
        super.initializeDefaultValues();
        if (localAddress == null) localAddress = "";
        if (privateKey == null) privateKey = "";
        if (peerPublicKey == null) peerPublicKey = "";
        if (peerPreSharedKey == null) peerPreSharedKey = "";
        if (mtu == null) mtu = 1420;
        if (reserved == null) reserved = "";

    }

    @Override
    public void serialize(ByteBufferOutput output) {
        output.writeInt(7);
        super.serialize(output);
        output.writeString(localAddress);
        output.writeString(privateKey);
        output.writeString(peerPublicKey);
        output.writeString(peerPreSharedKey);
        output.writeInt(mtu);
        output.writeString(reserved);

    }

    @Override
    public void deserialize(ByteBufferInput input) {
        int version = input.readInt();
        super.deserialize(input);
        localAddress = input.readString();
        privateKey = input.readString();
        peerPublicKey = input.readString();
        peerPreSharedKey = input.readString();
        mtu = input.readInt();
        reserved = input.readString();
        if (version >= 3 && version <= 6) {
            input.readInt(); input.readInt();
        }
        // Skip the retired version 4/5 tail solely to keep standard saved profiles readable.
        unsupportedStoredFormat = false;
        if (version == 4 || version == 5) {
            for (int i = 0; i < 5; i++) unsupportedStoredFormat |= input.readInt() != 0;
            for (int i = 0; i < 4; i++) unsupportedStoredFormat |= input.readLong() != 0L;
            if (version == 5) {
                unsupportedStoredFormat |= input.readBoolean();
                input.readString();
                int count = input.readInt();
                if (count < 0 || count > 1024) throw new IllegalArgumentException("Invalid saved profile");
                unsupportedStoredFormat |= count != 0;
                for (int i = 0; i < count; i++) {
                    input.readString();
                    input.readString();
                }
            }
        }
    }

    @NotNull
    @Override
    public WireGuardBean clone() {
        return KryoConverters.deserialize(new WireGuardBean(), KryoConverters.serialize(this));
    }

    public static final Creator<WireGuardBean> CREATOR = new CREATOR<WireGuardBean>() {
        @NonNull
        @Override
        public WireGuardBean newInstance() {
            return new WireGuardBean();
        }

        @Override
        public WireGuardBean[] newArray(int size) {
            return new WireGuardBean[size];
        }
    };
    @Override
    public boolean canTCPing() { return false; }
}
