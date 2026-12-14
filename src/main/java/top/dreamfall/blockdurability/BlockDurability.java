package top.dreamfall.blockdurability;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.dreamfall.blockdurability.client.ClientConfigHandler;

@Mod(BlockDurability.MOD_ID)
public class BlockDurability {
    public static final String MOD_ID = "blockdurability";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    // 注册游戏规则：/gamerule blockDurabilityHealSeconds <秒数> (-1 表示跟随配置文件)
    public static final GameRules.Key<GameRules.IntegerValue> RULE_BLOCK_HEAL_SECONDS =
            GameRules.register("blockDurabilityHealSeconds", GameRules.Category.MISC, GameRules.IntegerValue.create(-1));

    public BlockDurability(IEventBus modEventBus, ModContainer container) {
        // 在 NeoForge 加载配置前执行一次性旧配置迁移（备份旧文件 + 强制开启 useBulletDamage + 写入标志位防重复触发）
        BlockHPConfig.migratePreLoadConfig(BlockHPConfig.getConfigPath());

        // 注册配置
        container.registerConfig(ModConfig.Type.COMMON, BlockHPConfig.SPEC);

        // 客户端安全注册游戏内配置界面与快捷键绑定
        if (FMLEnvironment.dist.isClient()) {
            ClientConfigHandler.register(modEventBus, container);
        }

        // 注册内置顶层数据包（Pack.Position.TOP），确保永远在 mod_data (TaCZ) 之后加载，彻底移除栅栏/栅栏门/树叶的无条件忽略
        modEventBus.addListener((AddPackFindersEvent event) -> {
            event.addPackFinders(
                    ResourceLocation.fromNamespaceAndPath(MOD_ID, "resourcepacks/tacz_override"),
                    PackType.SERVER_DATA,
                    Component.literal("Block Durability - TaCZ Bullet Ignore Override"),
                    PackSource.BUILT_IN,
                    true,
                    Pack.Position.TOP
            );
        });

        // 监听配置加载与重载事件，确保热重载后白名单、跳弹白名单和血量覆盖即时生效
        modEventBus.addListener((ModConfigEvent.Loading event) -> {
            if (event.getConfig().getSpec() == BlockHPConfig.SPEC) {
                BlockHPManager.invalidateCache();
            }
        });
        modEventBus.addListener((ModConfigEvent.Reloading event) -> {
            if (event.getConfig().getSpec() == BlockHPConfig.SPEC) {
                BlockHPManager.invalidateCache();
            }
        });

        // 注册核心事件监听器（爆炸、自愈与区块生命周期，无 TaCZ 时亦可独立运行）
        NeoForge.EVENT_BUS.register(new BlockHPEventHandler());

        // 安全注册 TACZ 子弹直击事件监听（TACZ 未安装时静默跳过）
        try {
            Class.forName("com.tacz.guns.api.event.server.AmmoHitBlockEvent");
            NeoForge.EVENT_BUS.register(new TaczHitHandler());
            LOGGER.info("TACZ detected - Block Durability bullet hit handler registered!");
        } catch (ClassNotFoundException e) {
            LOGGER.info("TACZ not found - Block Durability will run in explosion-only mode until TACZ is installed.");
        }
    }
}
