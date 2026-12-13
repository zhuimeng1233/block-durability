package top.dreamfall.blockdurability;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.commons.lang3.tuple.Pair;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class BlockHPConfig {
    /**
     * 配置文件结构版本标志词。
     * v2.2.0 起设为 2：检测到旧配置文件缺少该标志或版本 < 2 时，仅执行一次自动备份并强制开启 general.useBulletDamage=true，
     * 随后写入 configVersion = 2，防止后续每次启动重复备份或覆盖用户的手动修改。
     */
    public static final int CURRENT_CONFIG_VERSION = 2;
    public static final String BACKUP_SUFFIX = ".pre-v2.2.bak";

    public static final ForgeConfigSpec SPEC;
    public static final Config CONFIG;

    /**
     * 供游戏内全量配置界面一次性保存的快照对象。
     */
    public record ConfigSnapshot(
            List<String> blockWhitelist,
            List<String> ricochetWhitelist,
            boolean enabled,
            boolean useBulletDamage,
            double damagePerHit,
            double bulletDamageMultiplier,
            int healTimeoutSeconds,
            double hardnessMultiplier,
            double minBlockHP,
            boolean penetrationEnabled,
            int penetrationMaxBlocks,
            double penetrationDamageRetention,
            double penetrationVelocityRetention,
            double penetrationMinOverflowDamage,
            boolean penetrationAllowShotgun,
            boolean ricochetEnabled,
            double ricochetMaxAngleDegrees,
            double ricochetDamageRetention,
            double ricochetVelocityRetention,
            double ricochetMinDamage,
            double ricochetMinSpeedMps,
            double ricochetSpreadDegrees,
            boolean explosionEnabled,
            double explosionDamageMultiplier,
            double explosionMaxRadius,
            boolean handleVanillaExplosions,
            boolean spawnBreakParticles,
            boolean playBreakSound,
            boolean dropItems
    ) {}

    // ========================
    // 通用
    // ========================
    public static ForgeConfigSpec.IntValue CONFIG_VERSION;
    public static ForgeConfigSpec.BooleanValue ENABLED;
    public static ForgeConfigSpec.DoubleValue DAMAGE_PER_HIT;
    public static ForgeConfigSpec.BooleanValue USE_BULLET_DAMAGE;
    public static ForgeConfigSpec.DoubleValue BULLET_DAMAGE_MULTIPLIER;
    public static ForgeConfigSpec.IntValue HEAL_TIMEOUT_SECONDS;

    // ========================
    // 白名单：只有匹配的方块才能被破坏
    // ========================
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> BLOCK_WHITELIST;

    // ========================
    // 血量计算：基于方块的硬度（与爆炸抗性正相关）
    // ========================
    public static ForgeConfigSpec.DoubleValue HARDNESS_MULTIPLIER;
    public static ForgeConfigSpec.DoubleValue MIN_BLOCK_HP;
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> BLOCK_HP_OVERRIDES;

    // ========================
    // 子弹穿透：高威力子弹击碎方块后继续穿透后续方块
    // ========================
    public static ForgeConfigSpec.BooleanValue PENETRATION_ENABLED;
    public static ForgeConfigSpec.IntValue PENETRATION_MAX_BLOCKS;
    public static ForgeConfigSpec.DoubleValue PENETRATION_DAMAGE_RETENTION;
    public static ForgeConfigSpec.DoubleValue PENETRATION_VELOCITY_RETENTION;
    public static ForgeConfigSpec.DoubleValue PENETRATION_MIN_OVERFLOW_DAMAGE;
    public static ForgeConfigSpec.BooleanValue PENETRATION_ALLOW_SHOTGUN;

    // ========================
    // 跳弹机制：白名单方块按掠射角触发跳弹（默认仅炼药锅）
    // ========================
    public static ForgeConfigSpec.BooleanValue RICOCHET_ENABLED;
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> RICOCHET_WHITELIST;
    public static ForgeConfigSpec.DoubleValue RICOCHET_MAX_ANGLE_DEGREES;
    public static ForgeConfigSpec.DoubleValue RICOCHET_DAMAGE_RETENTION;
    public static ForgeConfigSpec.DoubleValue RICOCHET_VELOCITY_RETENTION;
    public static ForgeConfigSpec.DoubleValue RICOCHET_MIN_DAMAGE;
    public static ForgeConfigSpec.DoubleValue RICOCHET_MIN_SPEED_MPS;
    public static ForgeConfigSpec.DoubleValue RICOCHET_SPREAD_DEGREES;

    // ========================
    // 爆炸耐久机制（TaCZ 爆炸、原版 TNT、苦力怕、模组爆炸）
    // ========================
    public static ForgeConfigSpec.BooleanValue EXPLOSION_ENABLED;
    public static ForgeConfigSpec.DoubleValue EXPLOSION_DAMAGE_MULTIPLIER;
    public static ForgeConfigSpec.DoubleValue EXPLOSION_MAX_RADIUS;
    public static ForgeConfigSpec.BooleanValue HANDLE_VANILLA_EXPLOSIONS;

    // ========================
    // 特效
    // ========================
    public static ForgeConfigSpec.BooleanValue SPAWN_BREAK_PARTICLES;
    public static ForgeConfigSpec.BooleanValue PLAY_BREAK_SOUND;
    public static ForgeConfigSpec.BooleanValue DROP_ITEMS;

    static {
        Pair<Config, ForgeConfigSpec> pair = new ForgeConfigSpec.Builder()
                .configure(BlockHPConfig::build);
        SPEC = pair.getRight();
        CONFIG = pair.getLeft();
    }

    private static Config build(ForgeConfigSpec.Builder builder) {
        builder.translation("blockdurability.configuration.section.general").push("general");
        CONFIG_VERSION = builder
                .comment("Internal config migration marker (v2.2 = 2). Do not lower unless you want one-time v2.2 migration to re-run.")
                .translation("blockdurability.configuration.general.configVersion")
                .defineInRange("configVersion", CURRENT_CONFIG_VERSION, 1, 1000);
        ENABLED = builder
                .comment("Enable the block durability system")
                .translation("blockdurability.configuration.general.enabled")
                .define("enabled", true);
        DAMAGE_PER_HIT = builder
                .comment("Damage dealt to a block per bullet hit (used when useBulletDamage is false)")
                .translation("blockdurability.configuration.general.damagePerHit")
                .defineInRange("damagePerHit", 1.0, 0.1, 100.0);
        USE_BULLET_DAMAGE = builder
                .comment("If true, use the bullet's entity damage * bulletDamageMultiplier as block damage (default: true since v2.2)")
                .translation("blockdurability.configuration.general.useBulletDamage")
                .define("useBulletDamage", true);
        BULLET_DAMAGE_MULTIPLIER = builder
                .comment("Multiplier when useBulletDamage is true")
                .translation("blockdurability.configuration.general.bulletDamageMultiplier")
                .defineInRange("bulletDamageMultiplier", 1.0, 0.0, 100.0);
        HEAL_TIMEOUT_SECONDS = builder
                .comment("Seconds of inactivity before a damaged block heals and clears cracks (0 to disable auto-healing)")
                .translation("blockdurability.configuration.general.healTimeoutSeconds")
                .defineInRange("healTimeoutSeconds", 180, 0, 86400);
        builder.pop();

        builder.translation("blockdurability.configuration.section.whitelist").push("whitelist");
        BLOCK_WHITELIST = builder
                .comment(
                        "Whitelist: only blocks matching these patterns can be damaged by bullets and explosions.",
                        "Three formats supported:",
                        "  \"tag:namespace:path\"  -> Block tag matching (auto-compatible with all mods!)",
                        "  \"modid:block_id\"     -> Exact name match",
                        "  \"modid:*pattern*\"    -> Wildcard name match",
                        "  \"all\"                -> Match ALL breakable blocks (skips air/bedrock/fluids)",
                        "Blocks NOT in this list will ignore block durability damage entirely.",
                        "",
                        "Default covers: glass, wood planks, logs, wooden doors/trapdoors/fences"
                )
                .translation("blockdurability.configuration.whitelist.blockWhitelist")
                .defineListAllowEmpty("blockWhitelist",
                        Arrays.asList(
                                // === 玻璃（Forge 1.20.1 标签 + Common Tags 双重兼容） ===
                                "tag:forge:glass",
                                "tag:forge:glass_panes",
                                "tag:c:glass_blocks",
                                "tag:c:glass_panes",
                                // === 木板 ===
                                "tag:minecraft:planks",
                                // === 原木 ===
                                "tag:minecraft:logs",
                                // === 树叶 ===
                                "tag:minecraft:leaves",
                                // === 木门 ===
                                "tag:minecraft:wooden_doors",
                                // === 木活板门 ===
                                "tag:minecraft:wooden_trapdoors",
                                // === 木栅栏 ===
                                "tag:minecraft:fences",
                                // === 栅栏门 ===
                                "tag:minecraft:fence_gates",
                                // === 木楼梯 ===
                                "tag:minecraft:wooden_stairs",
                                // === 木半砖 ===
                                "tag:minecraft:wooden_slabs",
                                // === 木按钮 ===
                                "tag:minecraft:wooden_buttons",
                                // === 木压力板 ===
                                "tag:minecraft:wooden_pressure_plates",
                                // === 告示牌 ===
                                "tag:minecraft:standing_signs",
                                "tag:minecraft:wall_signs",
                                "tag:minecraft:ceiling_hanging_signs",
                                "tag:minecraft:wall_hanging_signs"
                        ),
                        BlockHPConfig::isValidWhitelistEntry);
        builder.pop();

        builder.translation("blockdurability.configuration.section.hp_calculation").push("hp_calculation");
        HARDNESS_MULTIPLIER = builder
                .comment(
                        "Block HP = max(minBlockHP, blockHardness * hardnessMultiplier).",
                        "Block hardness correlates strongly with explosion resistance.",
                        "Examples with multiplier=1.5:",
                        "  Glass (hardness 0.3) -> HP = max(1, 0.3*1.5) = 1",
                        "  Oak Planks (2.0) -> HP = max(1, 2.0*1.5) = 3",
                        "  Oak Door (3.0)   -> HP = max(1, 3.0*1.5) = 4.5",
                        "  Stone (1.5)      -> HP = max(1, 1.5*1.5) = 2.25",
                        "  Obsidian (50.0)  -> HP = max(1, 50*1.5) = 75"
                )
                .translation("blockdurability.configuration.hp_calculation.hardnessMultiplier")
                .defineInRange("hardnessMultiplier", 1.5, 0.1, 100.0);
        MIN_BLOCK_HP = builder
                .comment("Minimum HP for any breakable block (prevents zero-HP blocks)")
                .translation("blockdurability.configuration.hp_calculation.minBlockHP")
                .defineInRange("minBlockHP", 1.0, 0.5, Double.MAX_VALUE);
        BLOCK_HP_OVERRIDES = builder
                .comment(
                        "Per-block HP overrides. Takes priority over the hardness formula.",
                        "Format: \"modid:block_id=hp\", supports wildcards.",
                        "Examples:",
                        "  \"minecraft:obsidian=20\"  - reduce obsidian to 20 HP",
                        "  \"minecraft:*glass*=1\"    - force all glass to 1 HP"
                )
                .translation("blockdurability.configuration.hp_calculation.blockHPOverrides")
                .defineListAllowEmpty("blockHPOverrides", Arrays.asList(),
                        BlockHPConfig::isValidHpOverride);
        builder.pop();

        builder.translation("blockdurability.configuration.section.penetration").push("penetration");
        PENETRATION_ENABLED = builder
                .comment("Allow high-damage bullets to keep flying after breaking a block and penetrate additional blocks along their trajectory")
                .translation("blockdurability.configuration.penetration.enabled")
                .define("enabled", true);
        PENETRATION_MAX_BLOCKS = builder
                .comment("Maximum number of additional blocks a single bullet can penetrate after breaking the first block (default: 10)")
                .translation("blockdurability.configuration.penetration.maxBlocks")
                .defineInRange("maxBlocks", 10, 1, 32);
        PENETRATION_DAMAGE_RETENTION = builder
                .comment("Fraction of overflow damage retained after breaking a block (e.g. 0.7 = 70% retained)")
                .translation("blockdurability.configuration.penetration.damageRetention")
                .defineInRange("damageRetention", 0.7, 0.05, 1.0);
        PENETRATION_VELOCITY_RETENTION = builder
                .comment("Fraction of bullet velocity retained after breaking a block (e.g. 0.85 = 85% speed retained)")
                .translation("blockdurability.configuration.penetration.velocityRetention")
                .defineInRange("velocityRetention", 0.85, 0.1, 1.0);
        PENETRATION_MIN_OVERFLOW_DAMAGE = builder
                .comment("Minimum remaining overflow damage required to continue penetrating the next block")
                .translation("blockdurability.configuration.penetration.minOverflowDamage")
                .defineInRange("minOverflowDamage", 0.5, 0.0, 100.0);
        PENETRATION_ALLOW_SHOTGUN = builder
                .comment("Whether multi-pellet shotgun rounds are allowed to penetrate broken blocks (false recommended for performance)")
                .translation("blockdurability.configuration.penetration.allowShotgun")
                .define("allowShotgun", false);
        builder.pop();

        builder.translation("blockdurability.configuration.section.ricochet").push("ricochet");
        RICOCHET_ENABLED = builder
                .comment("Enable whitelist-based bullet ricochet on configured blocks")
                .translation("blockdurability.configuration.ricochet.enabled")
                .define("enabled", true);
        RICOCHET_WHITELIST = builder
                .comment(
                        "Whitelist of blocks that can ricochet bullets. Uses the same format as blockWhitelist:",
                        "  \"tag:namespace:path\", \"modid:block_id\", or \"modid:*pattern*\".",
                        "Default only includes cauldrons (tag:minecraft:cauldrons)."
                )
                .translation("blockdurability.configuration.ricochet.ricochetWhitelist")
                .defineListAllowEmpty("ricochetWhitelist",
                        Arrays.asList("tag:minecraft:cauldrons"),
                        BlockHPConfig::isValidWhitelistEntry);
        RICOCHET_MAX_ANGLE_DEGREES = builder
                .comment("Maximum grazing angle (degrees between bullet direction and block surface) that triggers ricochet (1-90; default: 55)")
                .translation("blockdurability.configuration.ricochet.maxAngleDegrees")
                .defineInRange("maxAngleDegrees", 55.0, 1.0, 90.0);
        RICOCHET_DAMAGE_RETENTION = builder
                .comment("Fraction of bullet damage retained per ricochet (0.7 = loses 30% damage each bounce)")
                .translation("blockdurability.configuration.ricochet.damageRetention")
                .defineInRange("damageRetention", 0.7, 0.05, 0.99);
        RICOCHET_VELOCITY_RETENTION = builder
                .comment("Fraction of bullet speed retained per ricochet (0.7 = loses 30% speed each bounce)")
                .translation("blockdurability.configuration.ricochet.velocityRetention")
                .defineInRange("velocityRetention", 0.7, 0.05, 0.99);
        RICOCHET_MIN_DAMAGE = builder
                .comment("Minimum post-ricochet damage required to bounce; bullets below this threshold stop ricocheting")
                .translation("blockdurability.configuration.ricochet.minDamage")
                .defineInRange("minDamage", 1.0, 0.0, 100.0);
        RICOCHET_MIN_SPEED_MPS = builder
                .comment("Minimum post-ricochet bullet speed in m/s (blocks/tick * 20) required to bounce")
                .translation("blockdurability.configuration.ricochet.minSpeedMps")
                .defineInRange("minSpeedMps", 50.0, 0.0, 1000.0);
        RICOCHET_SPREAD_DEGREES = builder
                .comment("Random angular spread (in degrees) added to each ricochet reflection")
                .translation("blockdurability.configuration.ricochet.spreadDegrees")
                .defineInRange("spreadDegrees", 3.0, 0.0, 30.0);
        builder.pop();

        builder.translation("blockdurability.configuration.section.explosion").push("explosion");
        EXPLOSION_ENABLED = builder
                .comment("Whether explosions (TaCZ explosives, TNT, Creepers) deal AoE durability damage to blocks")
                .translation("blockdurability.configuration.explosion.enabled")
                .define("enabled", true);
        EXPLOSION_DAMAGE_MULTIPLIER = builder
                .comment("Damage multiplier for explosion AoE damage")
                .translation("blockdurability.configuration.explosion.damageMultiplier")
                .defineInRange("damageMultiplier", 1.0, 0.0, 100.0);
        EXPLOSION_MAX_RADIUS = builder
                .comment("Maximum explosion scan radius (in blocks) to prevent lag from huge custom explosions (default: 24)")
                .translation("blockdurability.configuration.explosion.maxRadius")
                .defineInRange("maxRadius", 24.0, 1.0, 64.0);
        HANDLE_VANILLA_EXPLOSIONS = builder
                .comment("Whether to handle vanilla explosions (TNT, Creepers, etc.) that did not break blocks directly")
                .translation("blockdurability.configuration.explosion.handleVanillaExplosions")
                .define("handleVanillaExplosions", true);
        builder.pop();

        builder.translation("blockdurability.configuration.section.effects").push("effects");
        SPAWN_BREAK_PARTICLES = builder
                .comment("Spawn block break particles when damaged")
                .translation("blockdurability.configuration.effects.spawnBreakParticles")
                .define("spawnBreakParticles", true);
        PLAY_BREAK_SOUND = builder
                .comment("Play block hit sound when damaged")
                .translation("blockdurability.configuration.effects.playBreakSound")
                .define("playBreakSound", true);
        DROP_ITEMS = builder
                .comment("Whether broken blocks drop items")
                .translation("blockdurability.configuration.effects.dropItems")
                .define("dropItems", false);
        builder.pop();

        return new Config();
    }

    public static boolean isValidWhitelistEntry(Object obj) {
        if (!(obj instanceof String str)) return false;
        String trimmed = str.trim();
        if (trimmed.isEmpty()) return false;
        if (trimmed.startsWith("tag:")) {
            String tagId = trimmed.substring(4).trim();
            if (tagId.isEmpty()) return false;
            ResourceLocation rl = ResourceLocation.tryParse(tagId);
            return rl != null && !rl.getPath().isEmpty();
        }
        return true;
    }

    public static boolean isValidHpOverride(Object obj) {
        if (!(obj instanceof String str)) return false;
        String[] parts = str.split("=", 2);
        if (parts.length != 2) return false;
        String key = parts[0].trim();
        if (key.isEmpty()) return false;
        try {
            float hp = Float.parseFloat(parts[1].trim());
            return Float.isFinite(hp) && hp > 0f;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public static class Config {}

    /**
     * 获取 Forge 正在运行环境的真实配置文件绝对路径。
     */
    public static Path getConfigPath() {
        try {
            return FMLPaths.CONFIGDIR.get().resolve(BlockDurability.MOD_ID + "-common.toml");
        } catch (Throwable t) {
            return Path.of("config", BlockDurability.MOD_ID + "-common.toml");
        }
    }

    /**
     * 启动时在 Forge 加载配置前执行的一次性旧配置迁移：
     * 1. 若配置文件不存在（全新安装），直接跳过，交由 Forge 按新版默认值生成（自带 configVersion = 2）。
     * 2. 若配置文件中已包含 general.configVersion >= CURRENT_CONFIG_VERSION，直接跳过，绝不重复备份或覆盖用户设置。
     * 3. 若为旧版配置文件（缺少标志词或版本 < 2）：
     *    - 将原文件备份为同目录下的 blockdurability-common.toml.pre-v2.2.bak（仅当备份不存在时创建，防无限重写）
     *    - 顺带迁移旧版 [healing].healTimeoutSeconds
     *    - 强制将 general.useBulletDamage 设为 true
     *    - 写入标志词 general.configVersion = CURRENT_CONFIG_VERSION 并落盘
     *
     * @return true 表示本次执行了迁移；false 表示无需迁移或跳过。
     */
    public static synchronized boolean migratePreLoadConfig(Path path) {
        if (path == null || Files.notExists(path)) {
            return false;
        }

        try (CommentedFileConfig config = CommentedFileConfig.builder(path).sync().build()) {
            config.load();

            Object verObj = config.get("general.configVersion");
            if (verObj instanceof Number num && num.intValue() >= CURRENT_CONFIG_VERSION) {
                return false;
            }

            // 仅在尚未存在对应版本备份时复制，防止任何异常情况下反复覆盖旧备份
            Path backupPath = path.resolveSibling(path.getFileName().toString() + BACKUP_SUFFIX);
            if (Files.notExists(backupPath)) {
                Files.copy(path, backupPath);
                BlockDurability.LOGGER.info("Backed up legacy Block Durability config to {}", backupPath.toAbsolutePath());
            }

            // 兼容更早版本的 [healing] 节迁移
            migrateLegacyConfig(config);

            // 一次性强制将旧配置的 general.useBulletDamage 切换回 true，并写入版本标志词
            config.set("general.useBulletDamage", true);
            config.set("general.configVersion", CURRENT_CONFIG_VERSION);
            config.save();

            BlockDurability.LOGGER.info(
                    "Migrated legacy Block Durability config to schema v{}: forced general.useBulletDamage = true.",
                    CURRENT_CONFIG_VERSION
            );
            return true;
        } catch (Exception e) {
            BlockDurability.LOGGER.warn("Skipped pre-load config migration due to error: {}", e.getMessage());
            return false;
        }
    }

    static boolean migrateLegacyConfig(CommentedFileConfig config) {
        Object legacyTimeout = config.get("healing.healTimeoutSeconds");
        if (!(legacyTimeout instanceof Number number)) {
            return false;
        }

        if (config.get("general.healTimeoutSeconds") == null) {
            config.set("general.healTimeoutSeconds", number.intValue());
        }
        config.remove("healing.healTimeoutSeconds");
        return true;
    }

    /**
     * 全量配置持久化（供新版四标签配置 UI 调用）。
     */
    public static synchronized boolean saveAndPersist(ConfigSnapshot snapshot) {
        return saveAndPersist(getConfigPath(), snapshot);
    }

    static synchronized boolean saveAndPersist(Path path, ConfigSnapshot s) {
        try {
            if (SPEC != null && SPEC.isLoaded()) {
                CONFIG_VERSION.set(CURRENT_CONFIG_VERSION);
                BLOCK_WHITELIST.set(new ArrayList<>(s.blockWhitelist()));
                RICOCHET_WHITELIST.set(new ArrayList<>(s.ricochetWhitelist()));

                ENABLED.set(s.enabled());
                USE_BULLET_DAMAGE.set(s.useBulletDamage());
                DAMAGE_PER_HIT.set(s.damagePerHit());
                BULLET_DAMAGE_MULTIPLIER.set(s.bulletDamageMultiplier());
                HEAL_TIMEOUT_SECONDS.set(s.healTimeoutSeconds());
                HARDNESS_MULTIPLIER.set(s.hardnessMultiplier());
                MIN_BLOCK_HP.set(s.minBlockHP());

                PENETRATION_ENABLED.set(s.penetrationEnabled());
                PENETRATION_MAX_BLOCKS.set(s.penetrationMaxBlocks());
                PENETRATION_DAMAGE_RETENTION.set(s.penetrationDamageRetention());
                PENETRATION_VELOCITY_RETENTION.set(s.penetrationVelocityRetention());
                PENETRATION_MIN_OVERFLOW_DAMAGE.set(s.penetrationMinOverflowDamage());
                PENETRATION_ALLOW_SHOTGUN.set(s.penetrationAllowShotgun());

                RICOCHET_ENABLED.set(s.ricochetEnabled());
                RICOCHET_MAX_ANGLE_DEGREES.set(s.ricochetMaxAngleDegrees());
                RICOCHET_DAMAGE_RETENTION.set(s.ricochetDamageRetention());
                RICOCHET_VELOCITY_RETENTION.set(s.ricochetVelocityRetention());
                RICOCHET_MIN_DAMAGE.set(s.ricochetMinDamage());
                RICOCHET_MIN_SPEED_MPS.set(s.ricochetMinSpeedMps());
                RICOCHET_SPREAD_DEGREES.set(s.ricochetSpreadDegrees());

                EXPLOSION_ENABLED.set(s.explosionEnabled());
                EXPLOSION_DAMAGE_MULTIPLIER.set(s.explosionDamageMultiplier());
                EXPLOSION_MAX_RADIUS.set(s.explosionMaxRadius());
                HANDLE_VANILLA_EXPLOSIONS.set(s.handleVanillaExplosions());

                SPAWN_BREAK_PARTICLES.set(s.spawnBreakParticles());
                PLAY_BREAK_SOUND.set(s.playBreakSound());
                DROP_ITEMS.set(s.dropItems());

                SPEC.save();
            } else {
                persistSnapshotFallback(path, s);
            }

            BlockDurability.LOGGER.info("Block Durability config successfully persisted to {}", path.toAbsolutePath());
            BlockHPManager.invalidateCache();
            return true;
        } catch (Exception e) {
            BlockDurability.LOGGER.error("Failed to persist config to disk: ", e);
            return false;
        }
    }

    /**
     * 兼容旧签名的持久化接口（供单元测试与外部调用方兼容）。
     */
    public static synchronized boolean saveAndPersist(List<String> whitelist,
                                                      boolean enabled,
                                                      boolean explosion,
                                                      boolean bulletDamage,
                                                      double hardness,
                                                      int healTimeout) {
        return saveAndPersist(getConfigPath(), whitelist, enabled, explosion, bulletDamage, hardness, healTimeout);
    }

    static synchronized boolean saveAndPersist(Path path,
                                               List<String> whitelist,
                                               boolean enabled,
                                               boolean explosion,
                                               boolean bulletDamage,
                                               double hardness,
                                               int healTimeout) {
        try {
            if (SPEC != null && SPEC.isLoaded()) {
                CONFIG_VERSION.set(CURRENT_CONFIG_VERSION);
                BLOCK_WHITELIST.set(new ArrayList<>(whitelist));
                ENABLED.set(enabled);
                EXPLOSION_ENABLED.set(explosion);
                USE_BULLET_DAMAGE.set(bulletDamage);
                HARDNESS_MULTIPLIER.set(hardness);
                HEAL_TIMEOUT_SECONDS.set(healTimeout);
                SPEC.save();
            } else {
                persistToDiskFallback(path, whitelist, enabled, explosion, bulletDamage, hardness, healTimeout);
            }

            BlockDurability.LOGGER.info("Block Durability config successfully persisted to {}", path.toAbsolutePath());
            BlockHPManager.invalidateCache();
            return true;
        } catch (Exception e) {
            BlockDurability.LOGGER.error("Failed to persist config to disk: ", e);
            return false;
        }
    }

    private static void persistSnapshotFallback(Path path, ConfigSnapshot s) throws Exception {
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (Files.notExists(path)) {
            Files.createFile(path);
        }

        CommentedFileConfig config = CommentedFileConfig.builder(path).sync().build();
        try {
            config.load();
            config.set("general.configVersion", CURRENT_CONFIG_VERSION);
            config.set("whitelist.blockWhitelist", new ArrayList<>(s.blockWhitelist()));
            config.set("ricochet.ricochetWhitelist", new ArrayList<>(s.ricochetWhitelist()));

            config.set("general.enabled", s.enabled());
            config.set("general.useBulletDamage", s.useBulletDamage());
            config.set("general.damagePerHit", s.damagePerHit());
            config.set("general.bulletDamageMultiplier", s.bulletDamageMultiplier());
            config.set("general.healTimeoutSeconds", s.healTimeoutSeconds());
            config.set("hp_calculation.hardnessMultiplier", s.hardnessMultiplier());
            config.set("hp_calculation.minBlockHP", s.minBlockHP());

            config.set("penetration.enabled", s.penetrationEnabled());
            config.set("penetration.maxBlocks", s.penetrationMaxBlocks());
            config.set("penetration.damageRetention", s.penetrationDamageRetention());
            config.set("penetration.velocityRetention", s.penetrationVelocityRetention());
            config.set("penetration.minOverflowDamage", s.penetrationMinOverflowDamage());
            config.set("penetration.allowShotgun", s.penetrationAllowShotgun());

            config.set("ricochet.enabled", s.ricochetEnabled());
            config.set("ricochet.maxAngleDegrees", s.ricochetMaxAngleDegrees());
            config.set("ricochet.damageRetention", s.ricochetDamageRetention());
            config.set("ricochet.velocityRetention", s.ricochetVelocityRetention());
            config.set("ricochet.minDamage", s.ricochetMinDamage());
            config.set("ricochet.minSpeedMps", s.ricochetMinSpeedMps());
            config.set("ricochet.spreadDegrees", s.ricochetSpreadDegrees());

            config.set("explosion.enabled", s.explosionEnabled());
            config.set("explosion.damageMultiplier", s.explosionDamageMultiplier());
            config.set("explosion.maxRadius", s.explosionMaxRadius());
            config.set("explosion.handleVanillaExplosions", s.handleVanillaExplosions());

            config.set("effects.spawnBreakParticles", s.spawnBreakParticles());
            config.set("effects.playBreakSound", s.playBreakSound());
            config.set("effects.dropItems", s.dropItems());
            config.save();
        } finally {
            config.close();
        }
    }

    private static void persistToDiskFallback(Path path,
                                              List<String> whitelist,
                                              boolean enabled,
                                              boolean explosion,
                                              boolean bulletDamage,
                                              double hardness,
                                              int healTimeout) throws Exception {
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (Files.notExists(path)) {
            Files.createFile(path);
        }

        CommentedFileConfig config = CommentedFileConfig.builder(path).sync().build();
        try {
            config.load();
            config.set("general.configVersion", CURRENT_CONFIG_VERSION);
            config.set("whitelist.blockWhitelist", new ArrayList<>(whitelist));
            config.set("general.enabled", enabled);
            config.set("general.useBulletDamage", bulletDamage);
            config.set("general.healTimeoutSeconds", healTimeout);
            config.set("hp_calculation.hardnessMultiplier", hardness);
            config.set("explosion.enabled", explosion);
            config.save();
        } finally {
            config.close();
        }
    }
}
