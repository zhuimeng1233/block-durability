package top.dreamfall.blockdurability.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import top.dreamfall.blockdurability.client.gui.BlockDurabilityScreen;

/**
 * 客户端配置界面、快捷键与指令注册处理器（物理端隔离，防服务端崩溃）。
 */
public class ClientConfigHandler {

    /**
     * 快捷打开方块耐久配置界面的按键绑定（默认分号键 ;，可在游戏按键设置中自定义）。
     */
    public static final KeyMapping OPEN_CONFIG_KEY = new KeyMapping(
            "key.blockdurability.open_config",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_SEMICOLON,
            "key.categories.blockdurability"
    );

    public static void register(IEventBus modEventBus, ModContainer container) {
        // 注册模组菜单 (Mods List) 中的 [配置] 按钮为仿 XRay 风格可视化管理面板
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (modContainer, parentScreen) -> new BlockDurabilityScreen(parentScreen));

        // 注册按键绑定到原版“按键绑定”设置菜单
        modEventBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(OPEN_CONFIG_KEY);
        });

        // 客户端每 tick 监听快捷键触发（仅游戏内无其他 GUI 打开时生效）
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            while (OPEN_CONFIG_KEY.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen == null && mc.player != null) {
                    mc.setScreen(new BlockDurabilityScreen(null));
                }
            }
        });

        // 注册游戏内客户端快捷指令 /bd config 与 /blockdurability 直接呼出可视化管理中心
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> {
            event.getDispatcher().register(
                    Commands.literal("blockdurability")
                            .then(Commands.literal("config")
                                    .executes(ctx -> {
                                        openConfigScreen();
                                        return 1;
                                    }))
                            .executes(ctx -> {
                                openConfigScreen();
                                return 1;
                            })
            );

            event.getDispatcher().register(
                    Commands.literal("bd")
                            .then(Commands.literal("config")
                                    .executes(ctx -> {
                                        openConfigScreen();
                                        return 1;
                                    }))
                            .executes(ctx -> {
                                openConfigScreen();
                                return 1;
                            })
            );
        });
    }

    private static void openConfigScreen() {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new BlockDurabilityScreen(mc.screen)));
    }
}
