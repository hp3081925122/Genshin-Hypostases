package org.hp.genshinhypostases;

import java.util.EnumMap;
import java.util.Map;
import net.neoforged.neoforge.common.ModConfigSpec;

// 七大无相系列全局战斗属性、百分比转阶段、超质壳防御、技能倍率与复苏机制配置。
public final class GenshinHypostasesConfig {
    public static final ModConfigSpec SPEC;

    public record BossAttrSpec(
            ModConfigSpec.DoubleValue maxHealth,
            ModConfigSpec.DoubleValue attackDamage,
            ModConfigSpec.DoubleValue armor
    ) {
    }

    public static final Map<HypostasisElement, BossAttrSpec> BOSS_ATTRIBUTES = new EnumMap<>(HypostasisElement.class);

    // 全局核心机制配置
    public static final ModConfigSpec.DoubleValue FOLLOW_RANGE;
    public static final ModConfigSpec.DoubleValue ENRAGE_HEALTH_RATIO;
    public static final ModConfigSpec.DoubleValue SHELL_DAMAGE_REDUCTION;
    public static final ModConfigSpec.IntValue CORE_EXPOSE_TICKS;
    public static final ModConfigSpec.BooleanValue ENABLE_REVIVAL_MECHANISM;
    public static final ModConfigSpec.IntValue REVIVAL_DURATION_TICKS;
    public static final ModConfigSpec.BooleanValue ARENA_INITIAL_GUARDIAN_SPAWN;
    public static final ModConfigSpec.IntValue ARENA_RESPAWN_COOLDOWN_SECONDS;

    // 通用与专属招式伤害倍率（实际伤害 = 对应无相当前基础攻击力 * 倍率）
    public static final ModConfigSpec.DoubleValue LIGHT_SKILL_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue MEDIUM_SKILL_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue HEAVY_SKILL_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue ULTIMATE_SKILL_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue PROJECTILE_SKILL_MULTIPLIER;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("七大无相各自的基础属性配置（仅在首次生成时通过 NBT 标记写入一次，不覆盖后续指令或 KubeJS 调整）",
                "Per-Hypostasis base attributes (applied once on initial spawn via NBT flag; never overwrites commands/KubeJS edits)")
                .push("boss_attributes");

        defineBossAttr(builder, HypostasisElement.ELECTRO, "无相之雷 (Aleph)", 320.0D, 12.0D, 10.0D);
        defineBossAttr(builder, HypostasisElement.ANEMO, "无相之风 (Beth)", 300.0D, 11.5D, 8.0D);
        defineBossAttr(builder, HypostasisElement.GEO, "无相之岩 (Gimel)", 360.0D, 13.0D, 14.0D);
        defineBossAttr(builder, HypostasisElement.CRYO, "无相之冰 (Daleth)", 330.0D, 12.5D, 11.0D);
        defineBossAttr(builder, HypostasisElement.PYRO, "无相之火 (Ayin)", 340.0D, 13.5D, 10.0D);
        defineBossAttr(builder, HypostasisElement.HYDRO, "无相之水 (He)", 310.0D, 11.5D, 9.0D);
        defineBossAttr(builder, HypostasisElement.DENDRO, "无相之草 (Zayin)", 340.0D, 12.5D, 10.0D);
        builder.pop();

        builder.comment("无相系列通用阶段、防御与复苏配置",
                "Global phase transition, outer shell defense and revival settings")
                .push("mechanics");
        FOLLOW_RANGE = builder
                .comment("无相系列索敌与追击范围", "Target aggro and follow range")
                .defineInRange("follow_range", 48.0D, 16.0D, 128.0D);
        ENRAGE_HEALTH_RATIO = builder
                .comment("进入高频二阶段的生命值百分比阈值（0.5 表示 50% 半血转阶段）",
                        "Health percentage threshold for enraged phase 2 (0.5 = 50% health)")
                .defineInRange("enrage_health_ratio", 0.50D, 0.05D, 0.95D);
        SHELL_DAMAGE_REDUCTION = builder
                .comment("超质壳闭合保护核心期间的减伤比例（1.0 为完全免疫常规攻击）",
                        "Damage reduction while outer shell cubes protect the core (1.0 = full immunity)")
                .defineInRange("shell_damage_reduction", 1.0D, 0.0D, 1.0D);
        CORE_EXPOSE_TICKS = builder
                .comment("招式结束后的核心暴露可输出窗口时长（单位：刻，20刻=1秒）",
                        "Duration in ticks of the vulnerable core exposure window after attacks")
                .defineInRange("core_expose_ticks", 85, 20, 400);
        ENABLE_REVIVAL_MECHANISM = builder
                .comment("是否启用各无相濒死复苏/净化阶段机制",
                        "Whether to enable each Hypostasis's near-death revival/purification phase")
                .define("enable_revival_mechanism", true);
        REVIVAL_DURATION_TICKS = builder
                .comment("濒死复苏阶段标准持续时间（单位：刻，默认 320 刻 = 16 秒）",
                        "Duration in ticks of the near-death revival phase")
                .defineInRange("revival_duration_ticks", 320, 80, 1_200);
        ARENA_INITIAL_GUARDIAN_SPAWN = builder
                .comment("自然生成的无相场地在玩家首次靠近祭坛时是否自动唤醒首只镇守无相",
                        "Whether naturally generated arenas automatically spawn an initial guardian Hypostasis when a player approaches")
                .define("arena_initial_guardian_spawn", true);
        ARENA_RESPAWN_COOLDOWN_SECONDS = builder
                .comment("场地中心无相复苏祭坛再次召唤首领的自然冷却时间（秒，手持紫水晶碎片或共鸣法杖可立即唤醒）",
                        "Cooldown in seconds before an arena altar can resummon its Hypostasis without a catalyst")
                .defineInRange("arena_respawn_cooldown_seconds", 180, 5, 86_400);
        builder.pop();

        builder.comment("技能伤害倍率分级配置（最终伤害 = 当前无相基础攻击力 * 对应技能倍率）",
                "Skill damage multipliers (final damage = boss base attack_damage * multiplier)")
                .push("skill_multipliers");
        PROJECTILE_SKILL_MULTIPLIER = builder
                .comment("高频弹幕/追踪晶弹/阵雨/落石单发伤害倍率",
                        "Rapid projectile / shard / rain / icicle hit multiplier")
                .defineInRange("projectile_multiplier", 0.78D, 0.1D, 50.0D);
        LIGHT_SKILL_MULTIPLIER = builder
                .comment("轻段连招/光墙/浪潮/鞭击第一段伤害倍率",
                        "Light combo / barrier / wave / whip hit multiplier")
                .defineInRange("light_skill_multiplier", 1.08D, 0.1D, 50.0D);
        MEDIUM_SKILL_MULTIPLIER = builder
                .comment("中段招式/冲锋/激光/落雷/跃豚扑击伤害倍率",
                        "Medium skill / charge / laser / lightning / dolphin leap multiplier")
                .defineInRange("medium_skill_multiplier", 1.32D, 0.1D, 50.0D);
        HEAVY_SKILL_MULTIPLIER = builder
                .comment("重击招式/巨岩锤/猜拳终段/刺球终跳/合掌巨浪伤害倍率",
                        "Heavy slam / rock hammer / final bounce / palm clap multiplier")
                .defineInRange("heavy_skill_multiplier", 1.55D, 0.1D, 50.0D);
        ULTIMATE_SKILL_MULTIPLIER = builder
                .comment("蓄力大招/高频地脉共振爆破/真空风暴爆发/荆棘收拢绞杀伤害倍率",
                        "Ultimate burst / geo high resonance / vacuum burst / thorn ring crush multiplier")
                .defineInRange("ultimate_skill_multiplier", 2.15D, 0.1D, 100.0D);
        builder.pop();

        SPEC = builder.build();
    }

    private static void defineBossAttr(ModConfigSpec.Builder builder, HypostasisElement el, String title,
                                       double hp, double atk, double armor) {
        builder.comment(title).push(el.id);
        ModConfigSpec.DoubleValue maxHp = builder
                .comment("最大生命值", "Maximum health")
                .defineInRange("max_health", hp, 20.0D, 1_000_000.0D);
        ModConfigSpec.DoubleValue attack = builder
                .comment("基础攻击力", "Base attack damage")
                .defineInRange("attack_damage", atk, 1.0D, 100_000.0D);
        ModConfigSpec.DoubleValue arm = builder
                .comment("基础护甲值", "Base armor")
                .defineInRange("armor", armor, 0.0D, 1_000.0D);
        builder.pop();
        BOSS_ATTRIBUTES.put(el, new BossAttrSpec(maxHp, attack, arm));
    }

    private GenshinHypostasesConfig() {
    }
}
