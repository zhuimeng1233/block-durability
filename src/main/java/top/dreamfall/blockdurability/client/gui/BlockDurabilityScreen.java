package top.dreamfall.blockdurability.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import top.dreamfall.blockdurability.BlockHPConfig;
import top.dreamfall.blockdurability.BlockHPManager;

import java.util.*;
import java.util.function.Consumer;

/**
 * Block Durability v2.2.0 多标签页可视化管理中心。
 * 四个分区清晰隔离：
 *   1. 破坏白名单（3D 图标、模糊搜索、一键手持/目视添加）
 *   2. 跳弹白名单（同款交互，随时增删跳弹方块）
 *   3. 核心与穿透（通用开关、子弹威力、硬度血量、穿透参数 +/- 精细步进）
 *   4. 跳弹与爆炸（跳弹角度/衰减/速度阈值、爆炸双轨参数、粒子与音效开关）
 */
public class BlockDurabilityScreen extends Screen {

    public record WhitelistItem(String rawEntry, String title, String subtitle, ItemStack icon, String badgeText) {}

    private enum Tab {
        BREAK_WHITELIST("破坏白名单"),
        RICOCHET_WHITELIST("跳弹白名单"),
        GENERAL_PENETRATION("核心与穿透"),
        RICOCHET_EXPLOSION("跳弹·爆炸·特效");

        final String label;
        Tab(String label) { this.label = label; }
    }

    private record SettingRow(String label, String valueText, int rowY, int colX, int colW) {}

    private final Screen parentScreen;
    private Tab activeTab = Tab.BREAK_WHITELIST;

    // 两个白名单列表数据
    private final List<String> currentBlockWhitelist = new ArrayList<>();
    private final List<String> currentRicochetWhitelist = new ArrayList<>();
    private final List<WhitelistItem> displayItems = new ArrayList<>();
    private final List<WhitelistItem> filteredItems = new ArrayList<>();

    // 全量配置临时状态
    private boolean enabled;
    private boolean useBulletDamage;
    private double damagePerHit;
    private double bulletDamageMultiplier;
    private int healTimeoutSeconds;
    private double hardnessMultiplier;
    private double minBlockHP;

    private boolean penetrationEnabled;
    private int penetrationMaxBlocks;
    private double penetrationDamageRetention;
    private double penetrationVelocityRetention;
    private double penetrationMinOverflowDamage;
    private boolean penetrationAllowShotgun;

    private boolean ricochetEnabled;
    private double ricochetMaxAngleDegrees;
    private double ricochetDamageRetention;
    private double ricochetVelocityRetention;
    private double ricochetMinDamage;
    private double ricochetMinSpeedMps;
    private double ricochetSpreadDegrees;

    private boolean explosionEnabled;
    private double explosionDamageMultiplier;
    private double explosionMaxRadius;
    private boolean handleVanillaExplosions;

    private boolean spawnBreakParticles;
    private boolean playBreakSound;
    private boolean dropItems;

    // UI 控件与绘制状态
    private EditBox searchBox;
    private int scrollOffset = 0;
    private static final int ROW_HEIGHT = 28;
    private final List<SettingRow> settingLabels = new ArrayList<>();
    private String leftSectionTitle = "";
    private String rightSectionTitle = "";

    private String statusFeedback = "";
    private int statusFeedbackColor = 0x55FF55;
    private long statusFeedbackTime = 0;

    public BlockDurabilityScreen(Screen parentScreen) {
        super(Component.literal("Block Durability 管理中心"));
        this.parentScreen = parentScreen;
        loadConfig();
    }

    private void loadConfig() {
        currentBlockWhitelist.clear();
        currentBlockWhitelist.addAll(BlockHPConfig.BLOCK_WHITELIST.get());

        currentRicochetWhitelist.clear();
        currentRicochetWhitelist.addAll(BlockHPConfig.RICOCHET_WHITELIST.get());

        enabled = BlockHPConfig.ENABLED.get();
        useBulletDamage = BlockHPConfig.USE_BULLET_DAMAGE.get();
        damagePerHit = BlockHPConfig.DAMAGE_PER_HIT.get();
        bulletDamageMultiplier = BlockHPConfig.BULLET_DAMAGE_MULTIPLIER.get();
        healTimeoutSeconds = BlockHPConfig.HEAL_TIMEOUT_SECONDS.get();
        hardnessMultiplier = BlockHPConfig.HARDNESS_MULTIPLIER.get();
        minBlockHP = BlockHPConfig.MIN_BLOCK_HP.get();

        penetrationEnabled = BlockHPConfig.PENETRATION_ENABLED.get();
        penetrationMaxBlocks = BlockHPConfig.PENETRATION_MAX_BLOCKS.get();
        penetrationDamageRetention = BlockHPConfig.PENETRATION_DAMAGE_RETENTION.get();
        penetrationVelocityRetention = BlockHPConfig.PENETRATION_VELOCITY_RETENTION.get();
        penetrationMinOverflowDamage = BlockHPConfig.PENETRATION_MIN_OVERFLOW_DAMAGE.get();
        penetrationAllowShotgun = BlockHPConfig.PENETRATION_ALLOW_SHOTGUN.get();

        ricochetEnabled = BlockHPConfig.RICOCHET_ENABLED.get();
        ricochetMaxAngleDegrees = BlockHPConfig.RICOCHET_MAX_ANGLE_DEGREES.get();
        ricochetDamageRetention = BlockHPConfig.RICOCHET_DAMAGE_RETENTION.get();
        ricochetVelocityRetention = BlockHPConfig.RICOCHET_VELOCITY_RETENTION.get();
        ricochetMinDamage = BlockHPConfig.RICOCHET_MIN_DAMAGE.get();
        ricochetMinSpeedMps = BlockHPConfig.RICOCHET_MIN_SPEED_MPS.get();
        ricochetSpreadDegrees = BlockHPConfig.RICOCHET_SPREAD_DEGREES.get();

        explosionEnabled = BlockHPConfig.EXPLOSION_ENABLED.get();
        explosionDamageMultiplier = BlockHPConfig.EXPLOSION_DAMAGE_MULTIPLIER.get();
        explosionMaxRadius = BlockHPConfig.EXPLOSION_MAX_RADIUS.get();
        handleVanillaExplosions = BlockHPConfig.HANDLE_VANILLA_EXPLOSIONS.get();

        spawnBreakParticles = BlockHPConfig.SPAWN_BREAK_PARTICLES.get();
        playBreakSound = BlockHPConfig.PLAY_BREAK_SOUND.get();
        dropItems = BlockHPConfig.DROP_ITEMS.get();

        rebuildDisplayItems();
    }

    public void addBlockEntry(String entry) {
        addWhitelistEntry(currentBlockWhitelist, entry, "破坏白名单");
    }

    public void addRicochetEntry(String entry) {
        addWhitelistEntry(currentRicochetWhitelist, entry, "跳弹白名单");
    }

    private void addWhitelistEntry(List<String> targetList, String entry, String listName) {
        String trimmed = entry.trim();
        if (!trimmed.isEmpty() && !targetList.contains(trimmed)) {
            targetList.add(0, trimmed);
            rebuildDisplayItems();
            saveConfig();
            showStatus("已添加到" + listName + ": " + trimmed, 0x55FF55);
        } else {
            showStatus("条目已存在或无效", 0xFFAAAA);
        }
    }

    private List<String> getActiveWhitelist() {
        return activeTab == Tab.RICOCHET_WHITELIST ? currentRicochetWhitelist : currentBlockWhitelist;
    }

    private void rebuildDisplayItems() {
        displayItems.clear();
        boolean isRicochet = (activeTab == Tab.RICOCHET_WHITELIST);
        for (String raw : getActiveWhitelist()) {
            displayItems.add(resolveItemInfo(raw, isRicochet));
        }
        filterItems(searchBox != null ? searchBox.getValue() : "");
    }

    private boolean hasAllKeyword(List<String> list) {
        for (String s : list) {
            if (BlockHPManager.isAllKeyword(s)) return true;
        }
        return false;
    }

    private void toggleAllKeyword(List<String> targetList, String listName) {
        if (hasAllKeyword(targetList)) {
            targetList.removeIf(BlockHPManager::isAllKeyword);
            rebuildDisplayItems();
            saveConfig();
            init();
            showStatus("已关闭" + listName + "全方块模式 (移除 all)", 0xFFAAAA);
        } else {
            targetList.add(0, "all");
            rebuildDisplayItems();
            saveConfig();
            init();
            showStatus("已添加 all：" + listName + "对所有方块生效！", 0x55FF55);
        }
    }

    private WhitelistItem resolveItemInfo(String raw, boolean isRicochet) {
        if (BlockHPManager.isAllKeyword(raw)) {
            return new WhitelistItem(
                    raw,
                    isRicochet ? "§e★ 所有方块可跳弹 (all)" : "§c★ 所有方块可破坏 (all)",
                    "关键字 all（自动跳过空气/基岩/流体）",
                    new ItemStack(Items.NETHER_STAR),
                    "全局生效"
            );
        }
        if (raw.startsWith("tag:")) {
            String tagId = raw.substring(4).trim();
            ResourceLocation rl = ResourceLocation.tryParse(tagId);
            ItemStack icon = new ItemStack(isRicochet ? Items.CAULDRON : Items.CHEST);
            String title = "#" + tagId;

            if (rl != null) {
                TagKey<Block> tagKey = TagKey.create(Registries.BLOCK, rl);
                var namedGroup = BuiltInRegistries.BLOCK.getTag(tagKey);
                if (namedGroup.isPresent()) {
                    for (Holder<Block> holder : namedGroup.get()) {
                        ItemStack s = new ItemStack(holder.value().asItem());
                        if (!s.isEmpty()) {
                            icon = s;
                            break;
                        }
                    }
                }
            }
            return new WhitelistItem(raw, title, "标签组 (Tag)", icon, isRicochet ? "跳弹标签" : "标签集合");
        }

        ResourceLocation rl = ResourceLocation.tryParse(raw);
        if (rl != null && BuiltInRegistries.BLOCK.containsKey(rl)) {
            Block block = BuiltInRegistries.BLOCK.get(rl);
            ItemStack stack = new ItemStack(block.asItem());
            String title = stack.isEmpty() ? block.getName().getString() : stack.getHoverName().getString();
            String badge;
            if (isRicochet) {
                badge = "可跳弹";
            } else {
                float hardness = block.defaultDestroyTime();
                float hp = (float) Math.max(minBlockHP, hardness * hardnessMultiplier);
                badge = String.format("%.1f HP", hp);
            }
            return new WhitelistItem(raw, title, raw, stack, badge);
        }

        return new WhitelistItem(raw, "通配符: " + raw, raw, new ItemStack(Items.BARRIER), isRicochet ? "跳弹通配" : "公式计算");
    }

    private void filterItems(String query) {
        filteredItems.clear();
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (WhitelistItem item : displayItems) {
            if (q.isEmpty()
                    || item.title.toLowerCase(Locale.ROOT).contains(q)
                    || item.subtitle.toLowerCase(Locale.ROOT).contains(q)
                    || item.rawEntry.toLowerCase(Locale.ROOT).contains(q)) {
                filteredItems.add(item);
            }
        }
        scrollOffset = 0;
    }

    private void showStatus(String text, int color) {
        this.statusFeedback = text;
        this.statusFeedbackColor = color;
        this.statusFeedbackTime = System.currentTimeMillis();
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.settingLabels.clear();
        this.searchBox = null;
        this.leftSectionTitle = "";
        this.rightSectionTitle = "";

        int margin = 12;
        int topBarY = 26;
        int tabHeight = 20;
        int contentTop = topBarY + tabHeight + 6;
        int bottomBarHeight = 24;
        int contentBottom = this.height - bottomBarHeight - 10;

        // ==================== 顶部 4 个分区标签页 ====================
        Tab[] tabs = Tab.values();
        int totalTabArea = this.width - margin * 2;
        int tabGap = 4;
        int tabWidth = (totalTabArea - tabGap * (tabs.length - 1)) / tabs.length;

        for (int i = 0; i < tabs.length; i++) {
            Tab tab = tabs[i];
            int tx = margin + i * (tabWidth + tabGap);
            String text = (tab == activeTab) ? ("§e§l▸ " + tab.label) : ("§7" + tab.label);
            Button tabBtn = Button.builder(Component.literal(text), btn -> {
                if (activeTab != tab) {
                    activeTab = tab;
                    scrollOffset = 0;
                    rebuildDisplayItems();
                    init();
                }
            }).bounds(tx, topBarY, tabWidth, tabHeight).build();
            this.addRenderableWidget(tabBtn);
        }

        // ==================== 分区主内容 ====================
        if (activeTab == Tab.BREAK_WHITELIST || activeTab == Tab.RICOCHET_WHITELIST) {
            initWhitelistTab(margin, contentTop, contentBottom);
        } else if (activeTab == Tab.GENERAL_PENETRATION) {
            initGeneralAndPenetrationTab(margin, contentTop, contentBottom);
        } else {
            initRicochetAndExplosionTab(margin, contentTop, contentBottom);
        }

        // ==================== 底部统一操作栏 ====================
        int bottomY = this.height - bottomBarHeight - 4;
        int closeW = 68;
        int saveW = 104;
        int closeX = this.width - margin - closeW;
        int saveX = closeX - saveW - 6;

        this.addRenderableWidget(Button.builder(Component.literal("§a§l✔ 保存并生效"), btn -> saveConfig())
                .bounds(saveX, bottomY, saveW, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("✕ 关闭"), btn -> onClose())
                .bounds(closeX, bottomY, closeW, 20).build());
    }

    private void initWhitelistTab(int margin, int contentTop, int contentBottom) {
        boolean isRicochet = (activeTab == Tab.RICOCHET_WHITELIST);
        int toolWidth = 148;
        int leftWidth = this.width - toolWidth - margin * 3;

        searchBox = new EditBox(this.font, margin + 6, contentTop + 6, leftWidth - 12, 18, Component.literal("搜索"));
        searchBox.setHint(Component.literal(isRicochet ? "搜索跳弹白名单方块、ID 或 Tag..." : "搜索破坏白名单方块、ID 或 Tag..."));
        searchBox.setResponder(this::filterItems);
        this.addRenderableWidget(searchBox);

        int toolX = this.width - toolWidth - margin;
        int btnY = contentTop + 6;
        int btnH = 18;
        int gap = 4;

        Consumer<String> addAction = isRicochet ? this::addRicochetEntry : this::addBlockEntry;
        String addTitle = isRicochet ? "添加到跳弹白名单" : "添加到破坏白名单";

        this.addRenderableWidget(Button.builder(Component.literal("§b＋ 添加方块/分类..."), btn -> {
            if (this.minecraft != null) {
                this.minecraft.setScreen(new AddBlockScreen(this, addTitle, addAction));
            }
        }).bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
        btnY += btnH + gap;

        this.addRenderableWidget(Button.builder(Component.literal("§e✋ 添加手持方块"), btn -> {
            if (this.minecraft != null && this.minecraft.player != null) {
                ItemStack handStack = this.minecraft.player.getMainHandItem();
                if (handStack.getItem() instanceof BlockItem bi) {
                    ResourceLocation id = BuiltInRegistries.BLOCK.getKey(bi.getBlock());
                    if (id != null) {
                        addAction.accept(id.toString());
                        return;
                    }
                }
            }
            showStatus("主手未持有任何方块！", 0xFF6666);
        }).bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
        btnY += btnH + gap;

        this.addRenderableWidget(Button.builder(Component.literal("§a👁 添加目视方块"), btn -> {
            if (this.minecraft != null && this.minecraft.level != null && this.minecraft.hitResult instanceof BlockHitResult bhr) {
                if (bhr.getType() == HitResult.Type.BLOCK) {
                    BlockState state = this.minecraft.level.getBlockState(bhr.getBlockPos());
                    ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                    if (id != null) {
                        addAction.accept(id.toString());
                        return;
                    }
                }
            }
            showStatus("准星未对准任何方块！", 0xFF6666);
        }).bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
        btnY += btnH + gap;

        if (isRicochet) {
            this.addRenderableWidget(Button.builder(Component.literal("§d📦 导入炼药锅/金属"), btn -> addRicochetPresets())
                    .bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
            btnY += btnH + gap;
            boolean allOn = hasAllKeyword(currentRicochetWhitelist);
            this.addRenderableWidget(Button.builder(
                    Component.literal(allOn ? "§a⚡ 全方块跳弹: 开(all)" : "§e⚡ 一键所有方块(all)"),
                    btn -> toggleAllKeyword(currentRicochetWhitelist, "跳弹白名单")
            ).bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
        } else {
            this.addRenderableWidget(Button.builder(Component.literal("§d📦 导入常用木/玻璃"), btn -> addBreakPresets())
                    .bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
            btnY += btnH + gap;
            boolean allOn = hasAllKeyword(currentBlockWhitelist);
            this.addRenderableWidget(Button.builder(
                    Component.literal(allOn ? "§a⚡ 全方块破坏: 开(all)" : "§c⚡ 一键所有方块(all)"),
                    btn -> toggleAllKeyword(currentBlockWhitelist, "破坏白名单")
            ).bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
        }
        btnY += btnH + gap + 5;

        // 右侧附带当前列表最常用的快速开关
        if (isRicochet) {
            this.addRenderableWidget(Button.builder(
                    Component.literal(ricochetEnabled ? "跳弹系统: §a开启" : "跳弹系统: §c关闭"),
                    btn -> { ricochetEnabled = !ricochetEnabled; saveConfig(); init(); }
            ).bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
            btnY += btnH + gap;
            this.addRenderableWidget(Button.builder(
                    Component.literal("跳弹角: §e" + (int) ricochetMaxAngleDegrees + "°"),
                    btn -> {
                        ricochetMaxAngleDegrees += 10.0;
                        if (ricochetMaxAngleDegrees > 90.0) ricochetMaxAngleDegrees = 15.0;
                        saveConfig();
                        init();
                    }
            ).bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
        } else {
            this.addRenderableWidget(Button.builder(
                    Component.literal(enabled ? "耐久系统: §a开启" : "耐久系统: §c关闭"),
                    btn -> { enabled = !enabled; saveConfig(); init(); }
            ).bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
            btnY += btnH + gap;
            this.addRenderableWidget(Button.builder(
                    Component.literal(useBulletDamage ? "子弹威力: §a真实" : "子弹威力: §7固定"),
                    btn -> { useBulletDamage = !useBulletDamage; saveConfig(); init(); }
            ).bounds(toolX + 4, btnY, toolWidth - 8, btnH).build());
        }
    }

    private void initGeneralAndPenetrationTab(int margin, int contentTop, int contentBottom) {
        leftSectionTitle = "§b通用与方块血量";
        rightSectionTitle = "§6子弹穿透（保活原子弹）";

        int gap = 10;
        int colW = (this.width - margin * 2 - gap) / 2;
        int leftX = margin;
        int rightX = margin + colW + gap;
        int rowStep = computeRowStep(contentTop, contentBottom, 7);
        int startY = contentTop + 22;

        // 左栏：通用 & 血量（7 项）
        int y = startY;
        addToggleRow(leftX, colW, y, "启用耐久系统", enabled, () -> enabled = !enabled); y += rowStep;
        addToggleRow(leftX, colW, y, "子弹真实威力", useBulletDamage, () -> useBulletDamage = !useBulletDamage); y += rowStep;
        addStepperRow(leftX, colW, y, "子弹伤害倍率", String.format("%.1fx", bulletDamageMultiplier),
                () -> bulletDamageMultiplier = clamp(round1(bulletDamageMultiplier - 0.1), 0.1, 10.0),
                () -> bulletDamageMultiplier = clamp(round1(bulletDamageMultiplier + 0.1), 0.1, 10.0)); y += rowStep;
        addStepperRow(leftX, colW, y, "固定伤害(关真实)", String.format("%.1f", damagePerHit),
                () -> damagePerHit = clamp(round1(damagePerHit - 0.5), 0.5, 50.0),
                () -> damagePerHit = clamp(round1(damagePerHit + 0.5), 0.5, 50.0)); y += rowStep;
        addStepperRow(leftX, colW, y, "硬度血量乘数", String.format("%.1fx", hardnessMultiplier),
                () -> hardnessMultiplier = clamp(round1(hardnessMultiplier - 0.5), 0.5, 20.0),
                () -> hardnessMultiplier = clamp(round1(hardnessMultiplier + 0.5), 0.5, 20.0)); y += rowStep;
        addStepperRow(leftX, colW, y, "最低方块血量", String.format("%.1f HP", minBlockHP),
                () -> minBlockHP = clamp(round1(minBlockHP - 0.5), 0.5, 20.0),
                () -> minBlockHP = clamp(round1(minBlockHP + 0.5), 0.5, 20.0)); y += rowStep;
        addStepperRow(leftX, colW, y, "自愈超时", healTimeoutSeconds == 0 ? "关闭" : (healTimeoutSeconds + "s"),
                () -> healTimeoutSeconds = Math.max(0, healTimeoutSeconds - 30),
                () -> healTimeoutSeconds = Math.min(600, healTimeoutSeconds + 30));

        // 右栏：子弹穿透（6 项）
        y = startY;
        addToggleRow(rightX, colW, y, "启用子弹穿透", penetrationEnabled, () -> penetrationEnabled = !penetrationEnabled); y += rowStep;
        addStepperRow(rightX, colW, y, "最大穿透块数", penetrationMaxBlocks + " 块",
                () -> penetrationMaxBlocks = Math.max(1, penetrationMaxBlocks - 1),
                () -> penetrationMaxBlocks = Math.min(32, penetrationMaxBlocks + 1)); y += rowStep;
        addStepperRow(rightX, colW, y, "穿墙伤害保留", Math.round(penetrationDamageRetention * 100) + "%",
                () -> penetrationDamageRetention = clamp(round2(penetrationDamageRetention - 0.05), 0.1, 1.0),
                () -> penetrationDamageRetention = clamp(round2(penetrationDamageRetention + 0.05), 0.1, 1.0)); y += rowStep;
        addStepperRow(rightX, colW, y, "穿墙速度保留", Math.round(penetrationVelocityRetention * 100) + "%",
                () -> penetrationVelocityRetention = clamp(round2(penetrationVelocityRetention - 0.05), 0.1, 1.0),
                () -> penetrationVelocityRetention = clamp(round2(penetrationVelocityRetention + 0.05), 0.1, 1.0)); y += rowStep;
        addStepperRow(rightX, colW, y, "最小溢出伤害", String.format("%.1f", penetrationMinOverflowDamage),
                () -> penetrationMinOverflowDamage = clamp(round1(penetrationMinOverflowDamage - 0.5), 0.0, 20.0),
                () -> penetrationMinOverflowDamage = clamp(round1(penetrationMinOverflowDamage + 0.5), 0.0, 20.0)); y += rowStep;
        addToggleRow(rightX, colW, y, "霰弹多弹丸穿透", penetrationAllowShotgun, () -> penetrationAllowShotgun = !penetrationAllowShotgun);
    }

    private void initRicochetAndExplosionTab(int margin, int contentTop, int contentBottom) {
        leftSectionTitle = "§e跳弹物理参数";
        rightSectionTitle = "§c爆炸与视听特效";

        int gap = 10;
        int colW = (this.width - margin * 2 - gap) / 2;
        int leftX = margin;
        int rightX = margin + colW + gap;
        int rowStep = computeRowStep(contentTop, contentBottom, 7);
        int startY = contentTop + 22;

        // 左栏：跳弹（7 项）
        int y = startY;
        addToggleRow(leftX, colW, y, "启用跳弹机制", ricochetEnabled, () -> ricochetEnabled = !ricochetEnabled); y += rowStep;
        addStepperRow(leftX, colW, y, "最大掠射角度", (int) ricochetMaxAngleDegrees + "°",
                () -> ricochetMaxAngleDegrees = clamp(ricochetMaxAngleDegrees - 5.0, 5.0, 90.0),
                () -> ricochetMaxAngleDegrees = clamp(ricochetMaxAngleDegrees + 5.0, 5.0, 90.0)); y += rowStep;
        addStepperRow(leftX, colW, y, "跳弹伤害保留", Math.round(ricochetDamageRetention * 100) + "%",
                () -> ricochetDamageRetention = clamp(round2(ricochetDamageRetention - 0.05), 0.1, 0.95),
                () -> ricochetDamageRetention = clamp(round2(ricochetDamageRetention + 0.05), 0.1, 0.95)); y += rowStep;
        addStepperRow(leftX, colW, y, "跳弹速度保留", Math.round(ricochetVelocityRetention * 100) + "%",
                () -> ricochetVelocityRetention = clamp(round2(ricochetVelocityRetention - 0.05), 0.1, 0.95),
                () -> ricochetVelocityRetention = clamp(round2(ricochetVelocityRetention + 0.05), 0.1, 0.95)); y += rowStep;
        addStepperRow(leftX, colW, y, "最小跳弹伤害", String.format("%.1f", ricochetMinDamage),
                () -> ricochetMinDamage = clamp(round1(ricochetMinDamage - 0.5), 0.0, 20.0),
                () -> ricochetMinDamage = clamp(round1(ricochetMinDamage + 0.5), 0.0, 20.0)); y += rowStep;
        addStepperRow(leftX, colW, y, "最小跳弹速度", (int) ricochetMinSpeedMps + " m/s",
                () -> ricochetMinSpeedMps = clamp(ricochetMinSpeedMps - 10.0, 0.0, 300.0),
                () -> ricochetMinSpeedMps = clamp(ricochetMinSpeedMps + 10.0, 0.0, 300.0)); y += rowStep;
        addStepperRow(leftX, colW, y, "随机散射角度", String.format("%.1f°", ricochetSpreadDegrees),
                () -> ricochetSpreadDegrees = clamp(round1(ricochetSpreadDegrees - 1.0), 0.0, 20.0),
                () -> ricochetSpreadDegrees = clamp(round1(ricochetSpreadDegrees + 1.0), 0.0, 20.0));

        // 右栏：爆炸 & 特效（7 项）
        y = startY;
        addToggleRow(rightX, colW, y, "启用爆炸耐久", explosionEnabled, () -> explosionEnabled = !explosionEnabled); y += rowStep;
        addStepperRow(rightX, colW, y, "爆炸伤害倍率", String.format("%.1fx", explosionDamageMultiplier),
                () -> explosionDamageMultiplier = clamp(round1(explosionDamageMultiplier - 0.2), 0.0, 10.0),
                () -> explosionDamageMultiplier = clamp(round1(explosionDamageMultiplier + 0.2), 0.0, 10.0)); y += rowStep;
        addStepperRow(rightX, colW, y, "爆炸扫描半径", (int) explosionMaxRadius + " 格",
                () -> explosionMaxRadius = clamp(explosionMaxRadius - 2.0, 2.0, 48.0),
                () -> explosionMaxRadius = clamp(explosionMaxRadius + 2.0, 2.0, 48.0)); y += rowStep;
        addToggleRow(rightX, colW, y, "处理原版爆炸", handleVanillaExplosions, () -> handleVanillaExplosions = !handleVanillaExplosions); y += rowStep;
        addToggleRow(rightX, colW, y, "碎裂与火花粒子", spawnBreakParticles, () -> spawnBreakParticles = !spawnBreakParticles); y += rowStep;
        addToggleRow(rightX, colW, y, "打击与跳弹音效", playBreakSound, () -> playBreakSound = !playBreakSound); y += rowStep;
        addToggleRow(rightX, colW, y, "破坏掉落物品", dropItems, () -> dropItems = !dropItems);
    }

    private int computeRowStep(int contentTop, int contentBottom, int maxRows) {
        int available = contentBottom - (contentTop + 26);
        int step = available / Math.max(1, maxRows);
        return Math.max(19, Math.min(24, step));
    }

    private void addToggleRow(int colX, int colW, int y, String label, boolean value, Runnable onToggle) {
        int btnW = 58;
        int btnH = 18;
        int btnX = colX + colW - btnW - 8;
        settingLabels.add(new SettingRow(label, "", y, colX, colW));
        this.addRenderableWidget(Button.builder(
                Component.literal(value ? "§a开启" : "§c关闭"),
                btn -> {
                    onToggle.run();
                    saveConfig();
                    init();
                }
        ).bounds(btnX, y, btnW, btnH).build());
    }

    private void addStepperRow(int colX, int colW, int y, String label, String valueText,
                               Runnable onMinus, Runnable onPlus) {
        int stepW = 18;
        int valW = 46;
        int btnH = 18;
        int plusX = colX + colW - stepW - 8;
        int minusX = plusX - valW - stepW - 4;

        settingLabels.add(new SettingRow(label, valueText, y, colX, colW));

        this.addRenderableWidget(Button.builder(Component.literal("-"), btn -> {
            onMinus.run();
            saveConfig();
            init();
        }).bounds(minusX, y, stepW, btnH).build());

        this.addRenderableWidget(Button.builder(Component.literal("+"), btn -> {
            onPlus.run();
            saveConfig();
            init();
        }).bounds(plusX, y, stepW, btnH).build());
    }

    private void addBreakPresets() {
        List<String> presets = List.of(
                "tag:c:glass_blocks", "tag:c:glass_panes",
                "tag:minecraft:planks", "tag:minecraft:logs",
                "tag:minecraft:leaves", "tag:minecraft:wooden_doors",
                "tag:minecraft:fences", "tag:minecraft:fence_gates"
        );
        int added = 0;
        for (String p : presets) {
            if (!currentBlockWhitelist.contains(p)) {
                currentBlockWhitelist.add(p);
                added++;
            }
        }
        rebuildDisplayItems();
        saveConfig();
        showStatus("已导入 " + added + " 个破坏预设标签", 0x55FF55);
    }

    private void addRicochetPresets() {
        List<String> presets = List.of(
                "tag:minecraft:cauldrons",
                "minecraft:iron_block",
                "minecraft:anvil",
                "minecraft:obsidian"
        );
        int added = 0;
        for (String p : presets) {
            if (!currentRicochetWhitelist.contains(p)) {
                currentRicochetWhitelist.add(p);
                added++;
            }
        }
        rebuildDisplayItems();
        saveConfig();
        showStatus("已导入 " + added + " 个跳弹预设", 0x55FF55);
    }

    private void saveConfig() {
        BlockHPConfig.ConfigSnapshot snapshot = new BlockHPConfig.ConfigSnapshot(
                currentBlockWhitelist,
                currentRicochetWhitelist,
                enabled,
                useBulletDamage,
                damagePerHit,
                bulletDamageMultiplier,
                healTimeoutSeconds,
                hardnessMultiplier,
                minBlockHP,
                penetrationEnabled,
                penetrationMaxBlocks,
                penetrationDamageRetention,
                penetrationVelocityRetention,
                penetrationMinOverflowDamage,
                penetrationAllowShotgun,
                ricochetEnabled,
                ricochetMaxAngleDegrees,
                ricochetDamageRetention,
                ricochetVelocityRetention,
                ricochetMinDamage,
                ricochetMinSpeedMps,
                ricochetSpreadDegrees,
                explosionEnabled,
                explosionDamageMultiplier,
                explosionMaxRadius,
                handleVanillaExplosions,
                spawnBreakParticles,
                playBreakSound,
                dropItems
        );
        boolean ok = BlockHPConfig.saveAndPersist(snapshot);

        if (this.minecraft != null) {
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, ok ? 1.2F : 0.6F));
        }
        if (ok) {
            showStatus("✔ 配置已保存并立即生效！", 0x55FF55);
        } else {
            showStatus("❌ 保存失败，请检查日志", 0xFFAAAA);
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);

        int margin = 12;
        int topBarY = 26;
        int tabHeight = 20;
        int contentTop = topBarY + tabHeight + 6;
        int bottomBarHeight = 24;
        int contentBottom = this.height - bottomBarHeight - 10;

        // 顶部主标题
        guiGraphics.drawString(this.font, "§lBlock Durability 方块耐久管理中心 §7v2.2.0", margin + 2, 10, 0xFFFFFF, true);

        if (activeTab == Tab.BREAK_WHITELIST || activeTab == Tab.RICOCHET_WHITELIST) {
            renderWhitelistTab(guiGraphics, mouseX, mouseY, margin, contentTop, contentBottom);
        } else {
            renderSettingsTab(guiGraphics, margin, contentTop, contentBottom);
        }

        // 底部状态提示
        if (!statusFeedback.isEmpty() && System.currentTimeMillis() - statusFeedbackTime < 3500) {
            guiGraphics.drawString(this.font, statusFeedback, margin + 2, this.height - 20, statusFeedbackColor, true);
        } else {
            guiGraphics.drawString(this.font, "§7快捷键: [;] 打开界面 · 修改即自动生效", margin + 2, this.height - 20, 0xAAAAAA, true);
        }

        // 渲染所有按钮与输入框
        for (net.minecraft.client.gui.components.Renderable renderable : this.renderables) {
            renderable.render(guiGraphics, mouseX, mouseY, partialTick);
        }
    }

    private void renderWhitelistTab(GuiGraphics guiGraphics, int mouseX, int mouseY,
                                    int margin, int contentTop, int contentBottom) {
        int toolWidth = 148;
        int leftWidth = this.width - toolWidth - margin * 3;
        boolean isRicochet = (activeTab == Tab.RICOCHET_WHITELIST);

        // 左侧列表面板
        guiGraphics.fill(margin - 1, contentTop - 1, margin + leftWidth + 1, contentBottom + 1, 0xFF444444);
        guiGraphics.fill(margin, contentTop, margin + leftWidth, contentBottom, 0xFF141414);

        int listTop = contentTop + 28;
        int listHeight = contentBottom - listTop;
        int totalHeight = filteredItems.size() * ROW_HEIGHT;
        int maxScroll = Math.max(0, totalHeight - listHeight);
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;

        guiGraphics.enableScissor(margin, listTop, margin + leftWidth, contentBottom);

        int startIndex = scrollOffset / ROW_HEIGHT;
        int visibleCount = listHeight / ROW_HEIGHT + 2;
        int endIndex = Math.min(filteredItems.size(), startIndex + visibleCount);

        for (int i = startIndex; i < endIndex; i++) {
            WhitelistItem item = filteredItems.get(i);
            int rowY = listTop + (i * ROW_HEIGHT) - scrollOffset;
            if (rowY + ROW_HEIGHT < listTop || rowY > contentBottom) continue;

            boolean isHovered = mouseX >= margin + 2 && mouseX <= margin + leftWidth - 8
                    && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT
                    && mouseY >= listTop && mouseY <= contentBottom;

            if (isHovered) {
                guiGraphics.fill(margin + 2, rowY, margin + leftWidth - 8, rowY + ROW_HEIGHT, 0x2AFFFFFF);
            }

            if (!item.icon.isEmpty()) {
                guiGraphics.renderItem(item.icon, margin + 6, rowY + 6);
            }

            guiGraphics.drawString(this.font, item.title, margin + 28, rowY + 4, isHovered ? 0xFFFFAA : 0xFFFFFF, true);
            guiGraphics.drawString(this.font, item.subtitle, margin + 28, rowY + 15, 0xFFAAAAAA, true);

            int badgeColor = isRicochet ? 0xFFFFD700 : 0xFF55FF55;
            int badgeW = this.font.width(item.badgeText);
            guiGraphics.drawString(this.font, item.badgeText, margin + leftWidth - 36 - badgeW, rowY + 9, badgeColor, true);

            boolean isDelHovered = mouseX >= margin + leftWidth - 26 && mouseX <= margin + leftWidth - 12
                    && mouseY >= rowY + 6 && mouseY <= rowY + 20
                    && mouseY >= listTop && mouseY <= contentBottom;
            guiGraphics.fill(margin + leftWidth - 26, rowY + 6, margin + leftWidth - 12, rowY + 20,
                    isDelHovered ? 0xCCFF4444 : 0x88FF2222);
            guiGraphics.drawCenteredString(this.font, "✕", margin + leftWidth - 19, rowY + 9, 0xFFFFFF);
        }

        guiGraphics.disableScissor();

        if (totalHeight > listHeight) {
            int scrollbarX = margin + leftWidth - 6;
            guiGraphics.fill(scrollbarX, listTop, scrollbarX + 3, contentBottom, 0xFF222222);
            int thumbH = Math.max(16, (int) ((float) listHeight / totalHeight * listHeight));
            int thumbY = listTop + (int) ((float) scrollOffset / maxScroll * (listHeight - thumbH));
            guiGraphics.fill(scrollbarX, thumbY, scrollbarX + 3, thumbY + thumbH, 0xFF888888);
        }

        // 右侧工具箱容器
        int toolX = this.width - toolWidth - margin;
        guiGraphics.fill(toolX - 1, contentTop - 1, toolX + toolWidth + 1, contentBottom + 1, 0xFF444444);
        guiGraphics.fill(toolX, contentTop, toolX + toolWidth, contentBottom, 0xFF181818);
    }

    private void renderSettingsTab(GuiGraphics guiGraphics, int margin, int contentTop, int contentBottom) {
        int gap = 10;
        int colW = (this.width - margin * 2 - gap) / 2;
        int leftX = margin;
        int rightX = margin + colW + gap;

        // 左卡片
        guiGraphics.fill(leftX - 1, contentTop - 1, leftX + colW + 1, contentBottom + 1, 0xFF444444);
        guiGraphics.fill(leftX, contentTop, leftX + colW, contentBottom, 0xFF161616);
        guiGraphics.drawString(this.font, leftSectionTitle, leftX + 8, contentTop + 6, 0xFFFFFF, true);
        guiGraphics.fill(leftX + 6, contentTop + 17, leftX + colW - 6, contentTop + 18, 0xFF333333);

        // 右卡片
        guiGraphics.fill(rightX - 1, contentTop - 1, rightX + colW + 1, contentBottom + 1, 0xFF444444);
        guiGraphics.fill(rightX, contentTop, rightX + colW, contentBottom, 0xFF161616);
        guiGraphics.drawString(this.font, rightSectionTitle, rightX + 8, contentTop + 6, 0xFFFFFF, true);
        guiGraphics.fill(rightX + 6, contentTop + 17, rightX + colW - 6, contentTop + 18, 0xFF333333);

        // 绘制每行配置项标签和中间数值
        for (SettingRow row : settingLabels) {
            guiGraphics.drawString(this.font, row.label, row.colX + 8, row.rowY + 5, 0xFFE8E8E8, true);
            if (!row.valueText.isEmpty()) {
                int centerX = row.colX + row.colW - 8 - 18 - 2 - 23;
                guiGraphics.drawCenteredString(this.font, "§e" + row.valueText, centerX, row.rowY + 5, 0xFFFFAA);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && (activeTab == Tab.BREAK_WHITELIST || activeTab == Tab.RICOCHET_WHITELIST)) {
            int margin = 12;
            int toolWidth = 148;
            int leftWidth = this.width - toolWidth - margin * 3;
            int contentTop = 52;
            int listTop = contentTop + 28;
            int contentBottom = this.height - 34;

            if (mouseX >= margin && mouseX <= margin + leftWidth && mouseY >= listTop && mouseY <= contentBottom) {
                int clickedIndex = (int) (mouseY - listTop + scrollOffset) / ROW_HEIGHT;
                if (clickedIndex >= 0 && clickedIndex < filteredItems.size()) {
                    WhitelistItem item = filteredItems.get(clickedIndex);
                    int rowY = listTop + (clickedIndex * ROW_HEIGHT) - scrollOffset;

                    if (mouseX >= margin + leftWidth - 26 && mouseX <= margin + leftWidth - 12
                            && mouseY >= rowY + 6 && mouseY <= rowY + 20) {
                        getActiveWhitelist().remove(item.rawEntry);
                        rebuildDisplayItems();
                        saveConfig();
                        if (this.minecraft != null) {
                            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.8F));
                        }
                        showStatus("已移除并生效: " + item.rawEntry, 0xFFAAAA);
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0 && (activeTab == Tab.BREAK_WHITELIST || activeTab == Tab.RICOCHET_WHITELIST)) {
            int margin = 12;
            int toolWidth = 148;
            int leftWidth = this.width - toolWidth - margin * 3;
            if (mouseX >= margin && mouseX <= margin + leftWidth) {
                int listTop = 80;
                int contentBottom = this.height - 34;
                int listHeight = contentBottom - listTop;
                int totalHeight = filteredItems.size() * ROW_HEIGHT;
                int maxScroll = Math.max(0, totalHeight - listHeight);
                scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) (scrollY * 28)));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        saveConfig();
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parentScreen);
        }
    }
}
