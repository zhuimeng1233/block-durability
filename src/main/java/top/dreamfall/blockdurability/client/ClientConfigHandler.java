package top.dreamfall.blockdurability.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.lwjgl.glfw.GLFW;
import top.dreamfall.blockdurability.client.gui.BlockDurabilityScreen;

/**
 * 客户端配置界面、快捷键与指令注册处理器 (Forge 1.20.1，物理端隔离，防服务端崩溃)。
 */
public class ClientConfigHandler {

    /** 默认按 ; 键直接打开 Block Durability 管理中心 */
    public static final KeyMapping OPEN_CONFIG_KEY = new KeyMapping(
            "key.blockdurability.open_config",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_SEMICOLON,
            "key.categories.blockdurability"
    );

    public static void register() {
        // 注册模组菜单 (Mods List) 中的 [配置] 按钮为可视化管理面板
        ModLoadingContext.get().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory(
                        (minecraft, parentScreen) -> new BlockDurabilityScreen(parentScreen)
                )
        );

        // 在 Mod 总线上注册按键绑定
        FMLJavaModLoadingContext.get().getModEventBus().addListener(ClientConfigHandler::onRegisterKeyMappings);

        // 注册客户端快捷指令与每帧按键监听
        MinecraftForge.EVENT_BUS.addListener(ClientConfigHandler::onRegisterClientCommands);
        MinecraftForge.EVENT_BUS.addListener(ClientConfigHandler::onClientTick);
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_CONFIG_KEY);
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        while (OPEN_CONFIG_KEY.consumeClick()) {
            mc.setScreen(new BlockDurabilityScreen(null));
        }
    }

    private static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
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
    }

    private static void openConfigScreen() {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new BlockDurabilityScreen(mc.screen)));
    }
}
