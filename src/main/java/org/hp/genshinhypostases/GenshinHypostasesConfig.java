package org.hp.genshinhypostases;

import java.util.EnumMap;
import java.util.Map;
import net.minecraftforge.common.ForgeConfigSpec;

// 七大无相系列全局战斗属性、多段连招节奏、百分比双阶段狂暴、超质壳防御、技能倍率与复苏机制配置。
public final class GenshinHypostasesConfig {
    public static final ForgeConfigSpec SPEC;

    public record BossAttrSpec(
            ForgeConfigSpec.DoubleValue maxHealth,
            ForgeConfigSpec.DoubleValue attackDamage,
            ForgeConfigSpec.DoubleValue armor
    ) {
    }

    public static final Map<HypostasisElement, BossAttrSpec> BOSS_ATTRIBUTES = new EnumMap<>(HypostasisElement.class);

    // 全局核心机制与连招节奏配置
    public static final ForgeConfigSpec.DoubleValue FOLLOW_RANGE;
    public static final ForgeConfigSpec.DoubleValue ENRAGE_HEALTH_RATIO;
    public static final ForgeConfigSpec.DoubleValue OVERDRIVE_HEALTH_RATIO;
    public static final ForgeConfigSpec.DoubleValue ENRAGED_DAMAGE_BONUS;
    public static final ForgeConfigSpec.DoubleValue OVERDRIVE_DAMAGE_BONUS;
    public static final ForgeConfigSpec.DoubleValue ELEMENTAL_PIERCE_RATIO;
    public static final ForgeConfigSpec.DoubleValue SHELL_DAMAGE_REDUCTION;
    public static final ForgeConfigSpec.IntValue COMBO_SKILLS_BEFORE_EXPOSE;
    public static final ForgeConfigSpec.IntValue COMBO_CHAIN_GAP_TICKS;
    public static final ForgeConfigSpec.IntValue POST_EXPOSE_CRUISE_TICKS;
    public static final ForgeConfigSpec.IntValue CORE_EXPOSE_TICKS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_REVIVAL_MECHANISM;
    public static final ForgeConfigSpec.DoubleValue REVIVAL_TRIGGER_HEALTH_RATIO;
    public static final ForgeConfigSpec.IntValue REVIVAL_DURATION_TICKS;
    public static final ForgeConfigSpec.BooleanValue ARENA_INITIAL_GUARDIAN_SPAWN;
    public static final ForgeConfigSpec.IntValue ARENA_RESPAWN_COOLDOWN_SECONDS;

    // 通用与专属招式伤害倍率（实际伤害 = 对应无相当前基础攻击力 * 倍率 * 阶段增幅）
    public static final ForgeConfigSpec.DoubleValue LIGHT_SKILL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue MEDIUM_SKILL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue HEAVY_SKILL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue ULTIMATE_SKILL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue PROJECTILE_SKILL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue ELECTRO_WIKI_DAMAGE_SCALE;
    public static final ForgeConfigSpec.DoubleValue ANEMO_WIKI_DAMAGE_SCALE;
    public static final ForgeConfigSpec.DoubleValue GEO_WIKI_DAMAGE_SCALE;
    public static final ForgeConfigSpec.DoubleValue CRYO_WIKI_DAMAGE_SCALE;
    public static final ForgeConfigSpec.DoubleValue PYRO_WIKI_DAMAGE_SCALE;
    public static final ForgeConfigSpec.DoubleValue HYDRO_WIKI_DAMAGE_SCALE;
    public static final ForgeConfigSpec.DoubleValue DENDRO_WIKI_DAMAGE_SCALE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("七大无相各自的基础属性配置（仅在首次生成时通过 NBT 标记写入一次，不覆盖后续指令或 KubeJS 调整）")
                .push("boss_attributes_v2");

        defineBossAttr(builder, HypostasisElement.ELECTRO, "无相之雷 (Aleph)", 500.0D, 17.5D, 14.0D);
        defineBossAttr(builder, HypostasisElement.ANEMO, "无相之风 (Beth)", 460.0D, 16.5D, 12.0D);
        defineBossAttr(builder, HypostasisElement.GEO, "无相之岩 (Gimel)", 560.0D, 18.5D, 18.0D);
        defineBossAttr(builder, HypostasisElement.CRYO, "无相之冰 (Daleth)", 500.0D, 17.5D, 15.0D);
        defineBossAttr(builder, HypostasisElement.PYRO, "无相之火 (Ayin)", 520.0D, 19.0D, 14.0D);
        defineBossAttr(builder, HypostasisElement.HYDRO, "无相之水 (He)", 540.0D, 20.5D, 13.0D);
        defineBossAttr(builder, HypostasisElement.DENDRO, "无相之草 (Zayin)", 540.0D, 18.0D, 14.0D);
        builder.pop();

        builder.comment("无相系列多段连招节奏、双阶段百分比狂暴、防御与场地复苏配置")
                .push("combat_tempo_v2");
        FOLLOW_RANGE = builder
                .comment("无相系列索敌与追击范围")
                .defineInRange("follow_range", 52.0D, 16.0D, 128.0D);
        ENRAGE_HEALTH_RATIO = builder
                .comment("进入高频狂暴二阶段的生命值百分比阈值（0.55 表示 55% 血量转入二阶段）")
                .defineInRange("enrage_health_ratio", 0.55D, 0.05D, 0.95D);
        OVERDRIVE_HEALTH_RATIO = builder
                .comment("进入深渊超载终段的生命值百分比阈值（0.25 表示 25% 血量进入极限连招态）")
                .defineInRange("overdrive_health_ratio", 0.25D, 0.05D, 0.85D);
        ENRAGED_DAMAGE_BONUS = builder
                .comment("二阶段狂暴态技能伤害倍率增幅系数")
                .defineInRange("enraged_damage_bonus", 1.20D, 1.0D, 5.0D);
        OVERDRIVE_DAMAGE_BONUS = builder
                .comment("25% 血量深渊超载态技能伤害倍率增幅系数")
                .defineInRange("overdrive_damage_bonus", 1.35D, 1.0D, 5.0D);
        ELEMENTAL_PIERCE_RATIO = builder
                .comment("技能总伤害中转化为穿透普通护甲的元素魔法伤害占比（总伤害仍严格由基础攻击力*倍率决定）")
                .defineInRange("elemental_pierce_ratio", 0.36D, 0.0D, 1.0D);
        SHELL_DAMAGE_REDUCTION = builder
                .comment("超质壳闭合保护核心期间的减伤比例（默认 0.75，即闭合时受 25% 伤害；设为 1.0 为完全免疫）")
                .defineInRange("shell_damage_reduction", 0.75D, 0.0D, 1.0D);
        COMBO_SKILLS_BEFORE_EXPOSE = builder
                .comment("一阶段每次暴露核心前连续施放的技能连段数（狂暴态自动+1，超载态自动+2）")
                .defineInRange("combo_skills_before_expose", 2, 1, 8);
        COMBO_CHAIN_GAP_TICKS = builder
                .comment("连招链内部上一招收招与下一招起手之间的极短衔接刻数（20刻=1秒）")
                .defineInRange("combo_chain_gap_ticks", 7, 1, 80);
        POST_EXPOSE_CRUISE_TICKS = builder
                .comment("核心暴露结束闭合外壳后重新发起下一轮连招的间隔刻数")
                .defineInRange("post_expose_cruise_ticks", 10, 2, 100);
        CORE_EXPOSE_TICKS = builder
                .comment("一整套连招结束后的核心暴露可输出窗口时长（单位：刻，20刻=1秒）")
                .defineInRange("core_expose_ticks", 52, 20, 400);
        ENABLE_REVIVAL_MECHANISM = builder
                .comment("是否启用各无相濒死复苏/净化阶段机制")
                .define("enable_revival_mechanism", true);
        REVIVAL_TRIGGER_HEALTH_RATIO = builder
                .comment("触发濒死复苏/净化阶段的生命值百分比阈值（0.05 表示 5% 生命值锁血转入复苏阶段）")
                .defineInRange("revival_trigger_health_ratio", 0.05D, 0.01D, 0.25D);
        REVIVAL_DURATION_TICKS = builder
                .comment("濒死复苏阶段标准持续时间（单位：刻，默认 300 刻 = 15 秒，与原神标准一致）")
                .defineInRange("revival_duration_ticks", 300, 80, 1_200);
        ARENA_INITIAL_GUARDIAN_SPAWN = builder
                .comment("自然生成的无相场地在玩家首次靠近祭坛时是否自动唤醒首只镇守无相")
                .define("arena_initial_guardian_spawn", true);
        ARENA_RESPAWN_COOLDOWN_SECONDS = builder
                .comment("场地中心无相复苏祭坛再次召唤首领的自然冷却时间（秒，手持紫水晶碎片或共鸣法杖可立即唤醒）")
                .defineInRange("arena_respawn_cooldown_seconds", 180, 5, 86_400);
        builder.pop();

        builder.comment("技能伤害倍率分级配置（最终伤害 = 当前无相基础攻击力 * 对应技能倍率 * 阶段增幅）")
                .push("skill_multipliers_v2");
        PROJECTILE_SKILL_MULTIPLIER = builder
                .comment("高频弹幕/追踪晶弹/阵雨/冰锥单发伤害倍率")
                .defineInRange("projectile_multiplier", 0.92D, 0.1D, 50.0D);
        LIGHT_SKILL_MULTIPLIER = builder
                .comment("轻段连招/光墙/扩散浪潮/长鞭初段伤害倍率")
                .defineInRange("light_skill_multiplier", 1.22D, 0.1D, 50.0D);
        MEDIUM_SKILL_MULTIPLIER = builder
                .comment("中段招式/高速冲锋/旋转激光/天雷/跃豚扑击伤害倍率")
                .defineInRange("medium_skill_multiplier", 1.50D, 0.1D, 50.0D);
        HEAVY_SKILL_MULTIPLIER = builder
                .comment("重击招式/巨岩锤/猜拳终段/刺球终跳/双浪合掌伤害倍率")
                .defineInRange("heavy_skill_multiplier", 1.82D, 0.1D, 50.0D);
        ULTIMATE_SKILL_MULTIPLIER = builder
                .comment("蓄力大招/高频地脉共振爆破/真空风暴爆发/荆棘收拢绞杀伤害倍率")
                .defineInRange("ultimate_skill_multiplier", 2.55D, 0.1D, 100.0D);
        ELECTRO_WIKI_DAMAGE_SCALE = builder
                .comment("无相之雷精确招式倍率总缩放系数（各招严格按原神标准 % ATK 倍率再乘此系数，默认 1.35）")
                .defineInRange("electro_wiki_damage_scale", 1.35D, 0.2D, 20.0D);
        ANEMO_WIKI_DAMAGE_SCALE = builder
                .comment("无相之风精确招式倍率总缩放系数（各招严格按原神标准 % ATK 倍率再乘此系数，默认 1.30）")
                .defineInRange("anemo_wiki_damage_scale", 1.30D, 0.2D, 20.0D);
        GEO_WIKI_DAMAGE_SCALE = builder
                .comment("无相之岩精确招式倍率总缩放系数（各招严格按原神标准 % ATK 倍率再乘此系数，默认 1.30）")
                .defineInRange("geo_wiki_damage_scale", 1.30D, 0.2D, 20.0D);
        CRYO_WIKI_DAMAGE_SCALE = builder
                .comment("无相之冰精确招式倍率总缩放系数（各招严格按原神标准 % ATK 倍率再乘此系数，默认 1.30）")
                .defineInRange("cryo_wiki_damage_scale", 1.30D, 0.2D, 20.0D);
        PYRO_WIKI_DAMAGE_SCALE = builder
                .comment("无相之火精确招式倍率总缩放系数（各招严格按原神标准 % ATK 倍率再乘此系数，默认 1.30）")
                .defineInRange("pyro_wiki_damage_scale", 1.30D, 0.2D, 20.0D);
        HYDRO_WIKI_DAMAGE_SCALE = builder
                .comment("无相之水精确招式倍率总缩放系数（各招严格按原神标准 % ATK 倍率再乘此系数，默认 1.25）")
                .defineInRange("hydro_wiki_damage_scale", 1.25D, 0.2D, 20.0D);
        DENDRO_WIKI_DAMAGE_SCALE = builder
                .comment("无相之草精确招式倍率总缩放系数（各招严格按原神标准 % ATK 倍率再乘此系数，默认 1.30）")
                .defineInRange("dendro_wiki_damage_scale", 1.30D, 0.2D, 20.0D);
        builder.pop();

        SPEC = builder.build();
    }

    private static void defineBossAttr(ForgeConfigSpec.Builder builder, HypostasisElement el, String title,
                                       double hp, double atk, double armor) {
        builder.comment(title).push(el.id);
        ForgeConfigSpec.DoubleValue maxHp = builder
                .comment("最大生命值")
                .defineInRange("max_health", hp, 20.0D, 1_000_000.0D);
        ForgeConfigSpec.DoubleValue attack = builder
                .comment("基础攻击力")
                .defineInRange("attack_damage", atk, 1.0D, 100_000.0D);
        ForgeConfigSpec.DoubleValue arm = builder
                .comment("基础护甲值")
                .defineInRange("armor", armor, 0.0D, 1_000.0D);
        builder.pop();
        BOSS_ATTRIBUTES.put(el, new BossAttrSpec(maxHp, attack, arm));
    }

    private GenshinHypostasesConfig() {
    }
}
