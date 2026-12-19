package com.videomap;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 全彩畫面資料：一整張 960x540 RGB24 畫面（約 1.5MB）。
 * 只有裝了 VideoMap 客戶端的玩家才會收到；沒裝的只收標準 64 色地圖封包。
 *
 * 客戶端用 baseMapId + 地圖 id 推得該地圖在網格中的位置，再從畫面取樣，
 * 因此每幀只需傳一份畫面，而不是 510 份地圖資料。
 */
public record FullFramePayload(int baseMapId, int columns, int rows,
                               int srcWidth, int srcHeight, byte[] rgb)
        implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<FullFramePayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath("videomap", "fullframe"));

    public static final StreamCodec<FriendlyByteBuf, FullFramePayload> CODEC =
            StreamCodec.of(FullFramePayload::encode, FullFramePayload::decode);

    private static void encode(FriendlyByteBuf buf, FullFramePayload p) {
        buf.writeInt(p.baseMapId);
        buf.writeVarInt(p.columns);
        buf.writeVarInt(p.rows);
        buf.writeVarInt(p.srcWidth);
        buf.writeVarInt(p.srcHeight);
        buf.writeBytes(p.rgb);
    }

    private static FullFramePayload decode(FriendlyByteBuf buf) {
        int base = buf.readInt();
        int cols = buf.readVarInt();
        int rows = buf.readVarInt();
        int w = buf.readVarInt();
        int h = buf.readVarInt();
        byte[] rgb = new byte[w * h * 3];
        buf.readBytes(rgb);
        return new FullFramePayload(base, cols, rows, w, h, rgb);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
