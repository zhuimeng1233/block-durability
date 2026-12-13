package top.dreamfall.blockdurability;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

public class BlockHPTest {

    @Test
    @DisplayName("通配符 Glob 转 Pattern 匹配测试")
    void testGlobPatternMatching() {
        Pattern exactPattern = BlockHPManager.globToPattern("minecraft:stone");
        assertTrue(exactPattern.matcher("minecraft:stone").matches());
        assertFalse(exactPattern.matcher("minecraft:stone_stairs").matches());
        assertFalse(exactPattern.matcher("other:minecraft:stone").matches());

        Pattern wildcardPattern = BlockHPManager.globToPattern("minecraft:*glass*");
        assertTrue(wildcardPattern.matcher("minecraft:glass").matches());
        assertTrue(wildcardPattern.matcher("minecraft:stained_glass").matches());
        assertTrue(wildcardPattern.matcher("minecraft:glass_pane").matches());
        assertFalse(wildcardPattern.matcher("custom:stained_glass").matches());

        Pattern prefixWildcard = BlockHPManager.globToPattern("*glass");
        assertTrue(prefixWildcard.matcher("minecraft:glass").matches());
        assertTrue(prefixWildcard.matcher("tinted_glass").matches());
        assertFalse(prefixWildcard.matcher("glass_pane").matches());
    }

    @Test
    @DisplayName("白名单条目合法性校验测试")
    void testWhitelistEntryValidation() {
        assertTrue(BlockHPConfig.isValidWhitelistEntry("tag:minecraft:planks"));
        assertTrue(BlockHPConfig.isValidWhitelistEntry("tag:forge:glass"));
        assertTrue(BlockHPConfig.isValidWhitelistEntry("tag:c:glass_blocks"));
        assertTrue(BlockHPConfig.isValidWhitelistEntry("minecraft:stone"));
        assertTrue(BlockHPConfig.isValidWhitelistEntry("minecraft:*glass*"));

        assertFalse(BlockHPConfig.isValidWhitelistEntry(""));
        assertFalse(BlockHPConfig.isValidWhitelistEntry("   "));
        assertFalse(BlockHPConfig.isValidWhitelistEntry("tag:"));
        assertFalse(BlockHPConfig.isValidWhitelistEntry("tag:invalid colon:spaced"));
        assertFalse(BlockHPConfig.isValidWhitelistEntry(123));
    }

    @Test
    @DisplayName("HP 覆盖条目合法性校验测试（防 NaN / 负数 / 无穷）")
    void testHpOverrideValidation() {
        assertTrue(BlockHPConfig.isValidHpOverride("minecraft:obsidian=20"));
        assertTrue(BlockHPConfig.isValidHpOverride("minecraft:*glass*=1.5"));
        assertTrue(BlockHPConfig.isValidHpOverride("tag:c:stone=10.0"));

        assertFalse(BlockHPConfig.isValidHpOverride("minecraft:obsidian=-5"));
        assertFalse(BlockHPConfig.isValidHpOverride("minecraft:obsidian=0"));
        assertFalse(BlockHPConfig.isValidHpOverride("minecraft:obsidian=NaN"));
        assertFalse(BlockHPConfig.isValidHpOverride("minecraft:obsidian=Infinity"));
        assertFalse(BlockHPConfig.isValidHpOverride("minecraft:obsidian=-Infinity"));

        assertFalse(BlockHPConfig.isValidHpOverride("minecraft:obsidian"));
        assertFalse(BlockHPConfig.isValidHpOverride("=20"));
        assertFalse(BlockHPConfig.isValidHpOverride("minecraft:obsidian="));
        assertFalse(BlockHPConfig.isValidHpOverride("minecraft:obsidian=abc"));
        assertFalse(BlockHPConfig.isValidHpOverride(""));
    }

    @Test
    @DisplayName("爆炸范围衰减伤害公式测试")
    void testExplosionDamageCalculation() {
        float effectiveRadius = 4.0f;
        float multiplier = 1.0f;
        float baseDamage = effectiveRadius * 4.0f * multiplier; // 16.0

        float falloffCenter = (float) Math.max(0.0f, 1.0f - (0.0 / effectiveRadius));
        assertEquals(16.0f, baseDamage * falloffCenter, 0.001f);

        float falloffMid = (float) Math.max(0.0f, 1.0f - (2.0 / effectiveRadius));
        assertEquals(8.0f, baseDamage * falloffMid, 0.001f);

        float falloffEdge = (float) Math.max(0.0f, 1.0f - (4.0 / effectiveRadius));
        assertEquals(0.0f, baseDamage * falloffEdge, 0.001f);

        float falloffOut = (float) Math.max(0.0f, 1.0f - (5.0 / effectiveRadius));
        assertEquals(0.0f, baseDamage * falloffOut, 0.001f);
    }

    @Test
    @DisplayName("NightConfig 持久化测试：多行白名单更新且保留其他配置")
    void testConfigPersistence(@TempDir Path tempDir) throws Exception {
        Path path = tempDir.resolve(BlockDurability.MOD_ID + "-common.toml");
        String initialContent = """
                [general]
                enabled = true
                useBulletDamage = false
                healTimeoutSeconds = 120
                damagePerHit = 2.0

                [whitelist]
                blockWhitelist = [
                  "minecraft:stone",
                  "minecraft:dirt"
                ]

                [hp_calculation]
                hardnessMultiplier = 1.5

                [explosion]
                enabled = true
                """;
        Files.writeString(path, initialContent);

        List<String> whitelist = List.of("minecraft:stone", "minecraft:end_stone");
        boolean result = BlockHPConfig.saveAndPersist(path, whitelist, true, true, false, 2.5, 180);
        assertTrue(result);

        try (CommentedFileConfig config = CommentedFileConfig.builder(path).sync().build()) {
            config.load();
            assertEquals(whitelist, config.get("whitelist.blockWhitelist"));
            assertEquals(true, config.get("general.enabled"));
            assertEquals(false, config.get("general.useBulletDamage"));
            assertEquals(BlockHPConfig.CURRENT_CONFIG_VERSION, ((Number) config.get("general.configVersion")).intValue());
            assertEquals(180, ((Number) config.get("general.healTimeoutSeconds")).intValue());
            assertEquals(2.5, ((Number) config.get("hp_calculation.hardnessMultiplier")).doubleValue(), 0.001);
            assertEquals(true, config.get("explosion.enabled"));
            assertEquals(2.0, ((Number) config.get("general.damagePerHit")).doubleValue(), 0.001);
        }
    }

    @Test
    @DisplayName("旧版 [healing] 自愈时间迁移到 [general]")
    void testLegacyHealTimeoutMigration(@TempDir Path tempDir) throws Exception {
        Path path = tempDir.resolve(BlockDurability.MOD_ID + "-common.toml");
        Files.writeString(path, """
                [general]
                enabled = true

                [healing]
                healTimeoutSeconds = 45
                """);

        try (CommentedFileConfig config = CommentedFileConfig.builder(path).sync().build()) {
            config.load();
            assertTrue(BlockHPConfig.migrateLegacyConfig(config));
            assertEquals(45, ((Number) config.get("general.healTimeoutSeconds")).intValue());
            assertNull(config.get("healing.healTimeoutSeconds"));
            config.save();
        }
    }

    @Test
    @DisplayName("v2.2 一次性旧配置迁移：强制开启 useBulletDamage、备份旧文件、防后续重复触发")
    void testPreLoadMigrationBacksUpOnceAndForcesBulletDamage(@TempDir Path tempDir) throws Exception {
        Path path = tempDir.resolve(BlockDurability.MOD_ID + "-common.toml");
        Path backupPath = tempDir.resolve(BlockDurability.MOD_ID + "-common.toml" + BlockHPConfig.BACKUP_SUFFIX);

        String legacyToml = """
                [general]
                enabled = true
                useBulletDamage = false
                healTimeoutSeconds = 120
                """;
        Files.writeString(path, legacyToml);

        // 首次启动：应触发迁移并生成 .pre-v2.2.bak 备份
        assertTrue(BlockHPConfig.migratePreLoadConfig(path));
        assertTrue(Files.exists(backupPath));
        assertEquals(legacyToml, Files.readString(backupPath));

        try (CommentedFileConfig config = CommentedFileConfig.builder(path).sync().build()) {
            config.load();
            assertEquals(true, config.get("general.useBulletDamage"));
            assertEquals(BlockHPConfig.CURRENT_CONFIG_VERSION, ((Number) config.get("general.configVersion")).intValue());

            // 模拟用户在新版本里手动把 useBulletDamage 改回 false
            config.set("general.useBulletDamage", false);
            config.save();
        }

        // 第二次启动：检测到 configVersion >= 2，必须跳过，不得覆写用户选择或重写备份
        assertFalse(BlockHPConfig.migratePreLoadConfig(path));
        assertEquals(legacyToml, Files.readString(backupPath));

        try (CommentedFileConfig config = CommentedFileConfig.builder(path).sync().build()) {
            config.load();
            assertEquals(false, config.get("general.useBulletDamage"));
            assertEquals(BlockHPConfig.CURRENT_CONFIG_VERSION, ((Number) config.get("general.configVersion")).intValue());
        }
    }

    @Test
    @DisplayName("全新安装（无配置文件）不触发迁移也不生成空备份")
    void testFreshInstallSkipsMigration(@TempDir Path tempDir) {
        Path path = tempDir.resolve(BlockDurability.MOD_ID + "-common.toml");
        Path backupPath = tempDir.resolve(BlockDurability.MOD_ID + "-common.toml" + BlockHPConfig.BACKUP_SUFFIX);

        assertFalse(BlockHPConfig.migratePreLoadConfig(path));
        assertFalse(Files.exists(path));
        assertFalse(Files.exists(backupPath));
    }

    @Test
    @DisplayName("all / * 关键字识别测试")
    void testAllKeywordRecognition() {
        assertTrue(BlockHPConfig.isValidWhitelistEntry("all"));
        assertTrue(BlockHPManager.isAllKeyword("all"));
        assertTrue(BlockHPManager.isAllKeyword("ALL"));
        assertTrue(BlockHPManager.isAllKeyword(" * "));
        assertFalse(BlockHPManager.isAllKeyword("minecraft:stone"));
        assertFalse(BlockHPManager.isAllKeyword("tag:minecraft:planks"));
    }
}
