package org.hp.genshinhypostases;

import net.minecraft.ChatFormatting;
import net.minecraft.world.BossEvent;

// 原神七大元素定义：统一管理各无相的元素标识、三层光影兼容 VFX 色彩、血条配色与刷怪蛋配色。
public enum HypostasisElement {
    ELECTRO("electro", BossEvent.BossBarColor.PURPLE, ChatFormatting.LIGHT_PURPLE,
            0x2B1947, 0xC77DFF,
            new float[]{0.42F, 0.16F, 0.86F}, new float[]{0.72F, 0.42F, 1.00F}, new float[]{0.96F, 0.90F, 1.00F}),
    ANEMO("anemo", BossEvent.BossBarColor.GREEN, ChatFormatting.AQUA,
            0x173D38, 0x5EEAD4,
            new float[]{0.08F, 0.58F, 0.52F}, new float[]{0.30F, 0.92F, 0.82F}, new float[]{0.92F, 1.00F, 0.99F}),
    GEO("geo", BossEvent.BossBarColor.YELLOW, ChatFormatting.GOLD,
            0x2B211B, 0xFBBF24,
            new float[]{0.72F, 0.36F, 0.04F}, new float[]{0.96F, 0.68F, 0.10F}, new float[]{1.00F, 0.96F, 0.78F}),
    CRYO("cryo", BossEvent.BossBarColor.BLUE, ChatFormatting.AQUA,
            0x112F52, 0xBAE6FD,
            new float[]{0.08F, 0.45F, 0.78F}, new float[]{0.48F, 0.82F, 0.99F}, new float[]{0.95F, 0.99F, 1.00F}),
    PYRO("pyro", BossEvent.BossBarColor.RED, ChatFormatting.RED,
            0x30140E, 0xFB923C,
            new float[]{0.78F, 0.14F, 0.08F}, new float[]{0.98F, 0.52F, 0.12F}, new float[]{1.00F, 0.96F, 0.72F}),
    HYDRO("hydro", BossEvent.BossBarColor.BLUE, ChatFormatting.BLUE,
            0x0B2242, 0x38BDF8,
            new float[]{0.04F, 0.36F, 0.78F}, new float[]{0.18F, 0.68F, 0.98F}, new float[]{0.90F, 0.98F, 1.00F}),
    DENDRO("dendro", BossEvent.BossBarColor.GREEN, ChatFormatting.GREEN,
            0x264223, 0x86EFAC,
            new float[]{0.12F, 0.56F, 0.18F}, new float[]{0.42F, 0.90F, 0.45F}, new float[]{0.92F, 1.00F, 0.80F});

    private static final HypostasisElement[] VALUES = values();

    public final String id;
    public final BossEvent.BossBarColor barColor;
    public final ChatFormatting chatColor;
    public final int eggPrimaryColor;
    public final int eggSecondaryColor;
    public final float[] haloRgb;
    public final float[] midRgb;
    public final float[] coreRgb;

    HypostasisElement(String id, BossEvent.BossBarColor barColor, ChatFormatting chatColor,
                      int eggPrimaryColor, int eggSecondaryColor,
                      float[] haloRgb, float[] midRgb, float[] coreRgb) {
        this.id = id;
        this.barColor = barColor;
        this.chatColor = chatColor;
        this.eggPrimaryColor = eggPrimaryColor;
        this.eggSecondaryColor = eggSecondaryColor;
        this.haloRgb = haloRgb;
        this.midRgb = midRgb;
        this.coreRgb = coreRgb;
    }

    public static HypostasisElement byOrdinal(int idx) {
        if (idx < 0 || idx >= VALUES.length) {
            return ELECTRO;
        }
        return VALUES[idx];
    }
}
