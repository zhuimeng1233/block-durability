package top.dreamfall.blockdurability;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 方块耐久管理 (v2.2.1)：
 * - 白名单制（支持 Tag / 精确名 / 通配符 / all 关键字）
 * - O(1) Block 级结果缓存（破坏白名单、跳弹白名单、最大血量、HP 覆盖），配置重载时自动失效
 * - 裂纹阶段去重发包，大幅减少高频扫射时的网络包开销
 * - 多维度安全隔离与超时自愈 / 区块卸载内存回收
 */
public class BlockHPManager {

    public record BlockKey(ResourceKey<Level> dimension, BlockPos pos) {}

    private record DamageState(float currentHP, float maxHP, int crackId, int lastCrackStage, long lastHitTime) {}

    private record HPOverride(Pattern pattern, float hp) {}

    private static final ConcurrentHashMap<BlockKey, DamageState> damagedBlocks = new ConcurrentHashMap<>();
    private static int nextCrackId = 0;

    /** 预编译：破坏 Tag 白名单 */
    private static final List<TagKey<Block>> tagWhitelist = new ArrayList<>();
    /** 预编译：破坏名字白名单正则表达式 */
    private static final List<Pattern> nameWhitelistPatterns = new ArrayList<>();
    /** 预编译：跳弹 Tag 白名单 */
    private static final List<TagKey<Block>> ricochetTagWhitelist = new ArrayList<>();
    /** 预编译：跳弹名字白名单正则表达式 */
    private static final List<Pattern> ricochetNameWhitelistPatterns = new ArrayList<>();
    /** 预编译的 HP 覆盖：Pattern → hp */
    private static final List<HPOverride> hpOverrides = new ArrayList<>();

    /** O(1) 按 Block 实例缓存查询结果，避免热路径重复字符串拼接与正则匹配 */
    private static final ConcurrentHashMap<Block, Boolean> breakableCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Block, Boolean> ricochetCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Block, Float> maxHpCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Block, Boolean> hpOverrideCache = new ConcurrentHashMap<>();

    /** 白名单包含 all / * 时启用全方块匹配 */
    private static volatile boolean breakAllBlocks = false;
    private static volatile boolean ricochetAllBlocks = false;
    private static volatile boolean compiled = false;

    public static boolean isAllKeyword(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        return t.equalsIgnoreCase("all") || t.equals("*");
    }

    // ==================== 公开 API ====================

    /**
     * 重置预编译缓存与 Block 级热路径缓存（配置热重载时调用）
     */
    public static synchronized void invalidateCache() {
        compiled = false;
        breakableCache.clear();
        ricochetCache.clear();
        maxHpCache.clear();
        hpOverrideCache.clear();
        BlockDurability.LOGGER.info("Block Durability cache invalidated due to config reload.");
    }

    /**
     * @return 方块是否在破坏白名单中（可被破坏）
     */
    public static boolean isBreakable(BlockState state) {
        if (state == null || state.isAir()) return false;

        compileIfNeeded();
        // 关键字 all：允许破坏所有非流体、非不可破坏（基岩等）方块，或显式配置了 HP 覆盖的方块
        if (breakAllBlocks) {
            return state.getFluidState().isEmpty()
                    && (state.getBlock().defaultDestroyTime() >= 0f || hasHpOverride(state));
        }
        return breakableCache.computeIfAbsent(state.getBlock(),
                b -> matchesWhitelist(state, tagWhitelist, nameWhitelistPatterns));
    }

    /**
     * @return 方块是否在跳弹白名单中（允许触发跳弹）
     */
    public static boolean isRicochetBlock(BlockState state) {
        if (state == null || state.isAir()) return false;

        compileIfNeeded();
        if (ricochetAllBlocks) {
            return state.getFluidState().isEmpty();
        }
        return ricochetCache.computeIfAbsent(state.getBlock(),
                b -> matchesWhitelist(state, ricochetTagWhitelist, ricochetNameWhitelistPatterns));
    }

    private static String getBlockIdString(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    private static boolean matchesWhitelist(BlockState state,
                                            List<TagKey<Block>> tags,
                                            List<Pattern> patterns) {
        // Tag 匹配（O(1)，优先）
        for (TagKey<Block> tag : tags) {
            if (state.is(tag)) return true;
        }
        if (patterns.isEmpty()) return false;

        // 名字匹配（正则 & 通配符）
        String id = getBlockIdString(state);
        for (Pattern pattern : patterns) {
            if (pattern.matcher(id).matches()) return true;
        }
        return false;
    }

    /**
     * 是否在 blockHPOverrides 中显式指定了该方块的具体血量
     */
    public static boolean hasHpOverride(BlockState state) {
        if (state == null) return false;
        compileIfNeeded();
        if (hpOverrides.isEmpty()) return false;
        return hpOverrideCache.computeIfAbsent(state.getBlock(), b -> {
            String id = getBlockIdString(state);
            for (HPOverride override : hpOverrides) {
                if (override.pattern().matcher(id).matches()) {
                    return true;
                }
            }
            return false;
        });
    }

    /**
     * 对方块造成伤害。不在白名单的方块会被忽略。
     * @return Optional.empty() = 方块已破坏；否则返回剩余 HP。
     */
    public static Optional<Float> damageBlock(Level level, BlockPos pos, BlockState state, float damage) {
        if (!(level instanceof ServerLevel serverLevel)) return Optional.of(0f);
        if (!isBreakable(state)) return Optional.of(0f);
        if (!Float.isFinite(damage) || damage <= 0) return Optional.of(0f);

        BlockKey key = new BlockKey(level.dimension(), pos.immutable());
        DamageState existing = damagedBlocks.get(key);
        float maxHP = getMaxHP(state);
        float currentHP;

        if (existing != null) {
            if (Math.abs(existing.maxHP - maxHP) > 0.01f) {
                clearCrackOverlay(serverLevel, pos, existing.crackId);
                damagedBlocks.remove(key);
                existing = null;
            }
        }

        currentHP = (existing != null) ? existing.currentHP : maxHP;
        float newHP = currentHP - damage;

        if (newHP <= 0) {
            damagedBlocks.remove(key);
            if (existing != null) clearCrackOverlay(serverLevel, pos, existing.crackId);
            level.destroyBlock(pos, BlockHPConfig.DROP_ITEMS.get());
            return Optional.empty();
        }

        int crackId = (existing != null) ? existing.crackId : allocateCrackId();
        int newStage = computeCrackStage(newHP, maxHP);
        damagedBlocks.put(key, new DamageState(newHP, maxHP, crackId, newStage, System.currentTimeMillis()));
        if (existing == null || newStage != existing.lastCrackStage()) {
            sendCrackProgress(serverLevel, pos, crackId, newStage);
        }
        return Optional.of(newHP);
    }

    /**
     * 获取方块最大 HP，优先采用覆盖项，否则基于硬度公式（按 Block 实例缓存）。
     */
    public static float getMaxHP(BlockState state) {
        compileIfNeeded();
        return maxHpCache.computeIfAbsent(state.getBlock(), b -> {
            if (!hpOverrides.isEmpty()) {
                String id = getBlockIdString(state);
                for (HPOverride override : hpOverrides) {
                    if (override.pattern().matcher(id).matches()) {
                        return override.hp();
                    }
                }
            }

            float hardness = b.defaultDestroyTime();
            float multiplier = BlockHPConfig.HARDNESS_MULTIPLIER.get().floatValue();
            float minHP = BlockHPConfig.MIN_BLOCK_HP.get().floatValue();
            float computed = hardness * multiplier;
            if (!Float.isFinite(computed) || computed < minHP) {
                return minHP;
            }
            return computed;
        });
    }

    public static float getCurrentHP(Level level, BlockPos pos, BlockState state) {
        DamageState existing = damagedBlocks.get(new BlockKey(level.dimension(), pos));
        return (existing != null) ? existing.currentHP : getMaxHP(state);
    }

    public static void onBlockRemoved(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            clearBlock(serverLevel, pos);
        } else {
            damagedBlocks.remove(new BlockKey(level.dimension(), pos.immutable()));
        }
    }

    /**
     * 清理指定位置的受损状态，并向附近玩家同步清除破坏裂纹。
     */
    public static void clearBlock(ServerLevel level, BlockPos pos) {
        BlockKey key = new BlockKey(level.dimension(), pos.immutable());
        DamageState removed = damagedBlocks.remove(key);
        if (removed != null) {
            clearCrackOverlay(level, pos, removed.crackId());
        }
    }

    /**
     * 维度/世界卸载时清理对应的受损缓存，防止内存泄漏。
     */
    public static void onLevelUnload(ServerLevel level) {
        damagedBlocks.keySet().removeIf(key -> key.dimension().equals(level.dimension()));
    }

    public static void clearAll() {
        damagedBlocks.clear();
    }

    /**
     * 定时自愈与内存清理：方块在设定时间内未受伤害则清除裂纹并回收内存。
     * 支持通过配置文件或 /gamerule blockDurabilityHealSeconds 动态调整。
     */
    public static void tick(ServerLevel level) {
        if (damagedBlocks.isEmpty()) return;

        int timeoutSeconds = BlockHPConfig.HEAL_TIMEOUT_SECONDS.get();
        if (level.getGameRules() != null) {
            int ruleVal = level.getGameRules().getInt(BlockDurability.RULE_BLOCK_HEAL_SECONDS);
            if (ruleVal >= 0) {
                timeoutSeconds = ruleVal;
            }
        }

        final int effectiveTimeoutSec = timeoutSeconds;
        long now = System.currentTimeMillis();
        long timeoutMs = (effectiveTimeoutSec > 0) ? effectiveTimeoutSec * 1000L : Long.MAX_VALUE;

        damagedBlocks.entrySet().removeIf(entry -> {
            if (!entry.getKey().dimension().equals(level.dimension())) return false;
            BlockPos p = entry.getKey().pos();
            if (!level.isLoaded(p)) return false;

            // 方块已被破坏（变成空气）或变成不可破坏方块 → 立即清理客户端裂纹并移出缓存
            BlockState current = level.getBlockState(p);
            if (current.isAir() || !isBreakable(current)) {
                clearCrackOverlay(level, p, entry.getValue().crackId());
                return true;
            }

            DamageState ds = entry.getValue();
            if (effectiveTimeoutSec > 0 && now - ds.lastHitTime() > timeoutMs) {
                clearCrackOverlay(level, p, ds.crackId());
                return true;
            }
            return false;
        });
    }

    /**
     * 区块卸载时清理对应的裂纹缓存，防止内存泄漏。
     */
    public static void onChunkUnload(ServerLevel level, ChunkPos chunkPos) {
        if (damagedBlocks.isEmpty()) return;
        damagedBlocks.entrySet().removeIf(entry -> {
            if (!entry.getKey().dimension().equals(level.dimension())) return false;
            BlockPos p = entry.getKey().pos();
            if ((p.getX() >> 4) == chunkPos.x && (p.getZ() >> 4) == chunkPos.z) {
                clearCrackOverlay(level, p, entry.getValue().crackId());
                return true;
            }
            return false;
        });
    }

    // ==================== 内部 ====================

    private static synchronized int allocateCrackId() {
        if (nextCrackId >= 2_000_000_000 || nextCrackId < 100_000) {
            nextCrackId = 100_000;
        }
        return nextCrackId++;
    }

    private static int computeCrackStage(float currentHP, float maxHP) {
        if (maxHP <= 0f) return 0;
        float ratio = 1f - (currentHP / maxHP);
        return Math.clamp((int) (ratio * 10), 0, 9);
    }

    private static void sendCrackProgress(ServerLevel level, BlockPos pos, int crackId, int progress) {
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) < 1024) {
                player.connection.send(
                        new net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket(
                                crackId, pos, progress));
            }
        }
    }

    private static void clearCrackOverlay(ServerLevel level, BlockPos pos, int crackId) {
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) < 1024) {
                player.connection.send(
                        new net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket(
                                crackId, pos, -1));
            }
        }
    }

    private static boolean compileWhitelistEntries(List<? extends String> rawEntries,
                                                   List<TagKey<Block>> targetTags,
                                                   List<Pattern> targetPatterns,
                                                   String listLabel) {
        targetTags.clear();
        targetPatterns.clear();
        boolean matchAll = false;

        for (String entry : rawEntries) {
            if (entry == null) continue;
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) continue;

            if (isAllKeyword(trimmed)) {
                matchAll = true;
                continue;
            }

            if (trimmed.startsWith("tag:")) {
                // Tag 匹配：tag:namespace:path
                String tagId = trimmed.substring(4).trim();
                ResourceLocation rl = tagId.isEmpty() ? null : ResourceLocation.tryParse(tagId);
                if (rl != null && !rl.getPath().isEmpty()) {
                    targetTags.add(TagKey.create(Registries.BLOCK, rl));
                } else {
                    BlockDurability.LOGGER.warn("Invalid tag in {}: '{}'. Skipping.", listLabel, trimmed);
                }
            } else {
                // 名字匹配（精确 / 通配符）
                targetPatterns.add(globToPattern(trimmed));
            }
        }
        return matchAll;
    }

    private static synchronized void compileIfNeeded() {
        if (compiled) return;

        breakableCache.clear();
        ricochetCache.clear();
        maxHpCache.clear();
        hpOverrideCache.clear();

        breakAllBlocks = compileWhitelistEntries(BlockHPConfig.BLOCK_WHITELIST.get(), tagWhitelist, nameWhitelistPatterns, "block whitelist");
        ricochetAllBlocks = compileWhitelistEntries(BlockHPConfig.RICOCHET_WHITELIST.get(), ricochetTagWhitelist, ricochetNameWhitelistPatterns, "ricochet whitelist");

        // 编译 HP 覆盖
        hpOverrides.clear();
        for (String entry : BlockHPConfig.BLOCK_HP_OVERRIDES.get()) {
            if (entry == null) continue;
            String[] parts = entry.split("=", 2);
            if (parts.length != 2) {
                BlockDurability.LOGGER.warn("Invalid format in HP override: '{}' (expected 'modid:block=hp'). Skipping.", entry);
                continue;
            }
            String key = parts[0].trim();
            if (key.isEmpty()) {
                BlockDurability.LOGGER.warn("Empty pattern in HP override: '{}'. Skipping.", entry);
                continue;
            }
            try {
                float hp = Float.parseFloat(parts[1].trim());
                if (!Float.isFinite(hp) || hp <= 0f) {
                    BlockDurability.LOGGER.warn("Invalid HP value in override: '{}' (must be a finite positive number). Skipping.", entry);
                    continue;
                }
                hpOverrides.add(new HPOverride(globToPattern(key), hp));
            } catch (NumberFormatException e) {
                BlockDurability.LOGGER.warn("Failed to parse HP number in override: '{}'. Skipping.", entry);
            }
        }

        compiled = true;
    }

    /**
     * 将通配符 glob 转为正则表达式 Pattern
     */
    public static Pattern globToPattern(String glob) {
        String regex = "^" + Pattern.quote(glob).replace("*", "\\E.*\\Q") + "$";
        return Pattern.compile(regex);
    }
}
