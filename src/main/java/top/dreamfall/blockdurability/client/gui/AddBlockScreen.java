package top.dreamfall.blockdurability.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 全局方块 & 方块分类（Tag）检索与添加弹窗 (NeoForge 1.21.1)。
 * 支持在「单个方块」与「方块分类 (Tag)」两个标签页间切换，并兼容破坏白名单与跳弹白名单复用。
 */
public class AddBlockScreen extends Screen {

    public record EntryInfo(String entryValue, String name, String subtitle, String badge, ItemStack stack) {}

    private enum Mode {
        BLOCKS,
        TAGS
    }

    private final BlockDurabilityScreen parentScreen;
    private final String titleText;
    private final Consumer<String> onSelect;

    private final List<EntryInfo> allBlocks = new ArrayList<>();
    private final List<EntryInfo> allTags = new ArrayList<>();
    private final List<EntryInfo> filteredEntries = new ArrayList<>();

    private Mode mode = Mode.BLOCKS;
    private EditBox searchBox;
    private int scrollOffset = 0;
    private static final int ITEM_ROW_HEIGHT = 26;

    public AddBlockScreen(BlockDurabilityScreen parentScreen) {
        this(parentScreen, "选择要添加的方块/分类", parentScreen::addBlockEntry);
    }

    public AddBlockScreen(BlockDurabilityScreen parentScreen, String titleText, Consumer<String> onSelect) {
        super(Component.literal(titleText));
        this.parentScreen = parentScreen;
        this.titleText = titleText;
        this.onSelect = onSelect;
        buildDatabases();
    }

    private void buildDatabases() {
        allBlocks.clear();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block == Blocks.AIR) continue;
            ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
            if (key == null) continue;

            String id = key.toString();
            ItemStack stack = new ItemStack(block.asItem());
            String name = stack.isEmpty() ? block.getName().getString() : stack.getHoverName().getString();
            allBlocks.add(new EntryInfo(id, name, id, "", stack));
        }

        allTags.clear();
        List<TagKey<Block>> tagKeys = BuiltInRegistries.BLOCK.getTagNames()
                .sorted(Comparator.comparing(k -> k.location().toString()))
                .toList();
        for (TagKey<Block> tagKey : tagKeys) {
            String tagLoc = tagKey.location().toString();
            ItemStack icon = new ItemStack(Items.CHEST);
            int count = 0;
            var namedOpt = BuiltInRegistries.BLOCK.getTag(tagKey);
            if (namedOpt.isPresent()) {
                for (Holder<Block> holder : namedOpt.get()) {
                    count++;
                    if (icon.getItem() == Items.CHEST) {
                        ItemStack s = new ItemStack(holder.value().asItem());
                        if (!s.isEmpty()) {
                            icon = s;
                        }
                    }
                }
            }
            if (count == 0) continue;
            allTags.add(new EntryInfo(
                    "tag:" + tagLoc,
                    "#" + tagLoc,
                    "tag:" + tagLoc,
                    count + " 块",
                    icon
            ));
        }

        filterEntries("");
    }

    private void filterEntries(String query) {
        filteredEntries.clear();
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<EntryInfo> source = (mode == Mode.TAGS) ? allTags : allBlocks;
        for (EntryInfo info : source) {
            if (q.isEmpty()
                    || info.name.toLowerCase(Locale.ROOT).contains(q)
                    || info.subtitle.toLowerCase(Locale.ROOT).contains(q)
                    || info.entryValue.toLowerCase(Locale.ROOT).contains(q)) {
                filteredEntries.add(info);
            }
        }
        scrollOffset = 0;
    }

    @Override
    protected void init() {
        String prevQuery = searchBox != null ? searchBox.getValue() : "";
        this.clearWidgets();

        int winWidth = Math.min(350, this.width - 32);
        int winHeight = Math.min(280, this.height - 32);
        int winX = (this.width - winWidth) / 2;
        int winY = (this.height - winHeight) / 2;

        // 顶部模式切换：单个方块 / 方块分类 (Tag)
        int tabY = winY + 24;
        int tabW = (winWidth - 22) / 2;
        this.addRenderableWidget(Button.builder(
                Component.literal(mode == Mode.BLOCKS ? "§e§l▸ 单个方块 (" + allBlocks.size() + ")" : "§7单个方块 (" + allBlocks.size() + ")"),
                btn -> {
                    if (mode != Mode.BLOCKS) {
                        mode = Mode.BLOCKS;
                        filterEntries(searchBox != null ? searchBox.getValue() : "");
                        init();
                    }
                }
        ).bounds(winX + 8, tabY, tabW, 18).build());

        this.addRenderableWidget(Button.builder(
                Component.literal(mode == Mode.TAGS ? "§b§l▸ 方块分类 Tag (" + allTags.size() + ")" : "§7方块分类 Tag (" + allTags.size() + ")"),
                btn -> {
                    if (mode != Mode.TAGS) {
                        mode = Mode.TAGS;
                        filterEntries(searchBox != null ? searchBox.getValue() : "");
                        init();
                    }
                }
        ).bounds(winX + 8 + tabW + 6, tabY, tabW, 18).build());

        int bottomY = winY + winHeight - 26;
        int searchWidth = winWidth - 75;

        searchBox = new EditBox(this.font, winX + 8, bottomY, searchWidth, 18, Component.literal("搜索"));
        searchBox.setHint(Component.literal(mode == Mode.TAGS
                ? "搜索分类标签（如 planks / glass / logs / wool）..."
                : "输入方块名称或 ID..."));
        searchBox.setValue(prevQuery);
        searchBox.setResponder(this::filterEntries);
        this.addRenderableWidget(searchBox);

        this.addRenderableWidget(Button.builder(Component.literal("取消"), btn -> {
            if (this.minecraft != null) {
                this.minecraft.setScreen(this.parentScreen);
            }
        }).bounds(winX + 8 + searchWidth + 6, bottomY, 52, 18).build());

        this.setInitialFocus(searchBox);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);

        int winWidth = Math.min(350, this.width - 32);
        int winHeight = Math.min(280, this.height - 32);
        int winX = (this.width - winWidth) / 2;
        int winY = (this.height - winHeight) / 2;

        guiGraphics.fill(winX - 2, winY - 2, winX + winWidth + 2, winY + winHeight + 2, 0xFF444444);
        guiGraphics.fill(winX - 1, winY - 1, winX + winWidth + 1, winY + winHeight + 1, 0xFFB0B0B0);
        guiGraphics.fill(winX, winY, winX + winWidth, winY + winHeight, 0xFF141414);

        String modeHint = (mode == Mode.TAGS) ? "分类 Tag" : "方块";
        guiGraphics.drawString(this.font, "§l" + titleText + " · " + modeHint + " (" + filteredEntries.size() + ")",
                winX + 10, winY + 8, 0xFFFFFF, true);

        guiGraphics.fill(winX + 8, winY + 46, winX + winWidth - 8, winY + 47, 0xFF333333);

        int listTop = winY + 49;
        int listBottom = winY + winHeight - 32;
        int listHeight = listBottom - listTop;
        int visibleCount = listHeight / ITEM_ROW_HEIGHT;

        int totalHeight = filteredEntries.size() * ITEM_ROW_HEIGHT;
        int maxScroll = Math.max(0, totalHeight - listHeight);
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;

        guiGraphics.enableScissor(winX + 4, listTop, winX + winWidth - 4, listBottom);

        int startIndex = scrollOffset / ITEM_ROW_HEIGHT;
        int endIndex = Math.min(filteredEntries.size(), startIndex + visibleCount + 2);

        for (int i = startIndex; i < endIndex; i++) {
            EntryInfo info = filteredEntries.get(i);
            int rowY = listTop + (i * ITEM_ROW_HEIGHT) - scrollOffset;

            if (rowY + ITEM_ROW_HEIGHT < listTop || rowY > listBottom) continue;

            boolean isHovered = mouseX >= winX + 6 && mouseX <= winX + winWidth - 14
                    && mouseY >= rowY && mouseY < rowY + ITEM_ROW_HEIGHT
                    && mouseY >= listTop && mouseY <= listBottom;

            if (isHovered) {
                guiGraphics.fill(winX + 6, rowY, winX + winWidth - 14, rowY + ITEM_ROW_HEIGHT, 0x2AFFFFFF);
            }

            if (!info.stack.isEmpty()) {
                guiGraphics.renderItem(info.stack, winX + 8, rowY + 5);
            }

            guiGraphics.drawString(this.font, info.name, winX + 30, rowY + 4, isHovered ? 0xFFFFAA : 0xFFFFFF, true);
            guiGraphics.drawString(this.font, info.subtitle, winX + 30, rowY + 14, 0xFFAAAAAA, true);

            if (!info.badge.isEmpty()) {
                int bw = this.font.width(info.badge);
                guiGraphics.drawString(this.font, info.badge, winX + winWidth - 18 - bw, rowY + 9, 0xFF55FFFF, true);
            }
        }

        guiGraphics.disableScissor();

        if (totalHeight > listHeight) {
            int scrollbarX = winX + winWidth - 10;
            guiGraphics.fill(scrollbarX, listTop, scrollbarX + 4, listBottom, 0xFF222222);

            int thumbHeight = Math.max(16, (int) ((float) listHeight / totalHeight * listHeight));
            int thumbY = listTop + (int) ((float) scrollOffset / maxScroll * (listHeight - thumbHeight));
            guiGraphics.fill(scrollbarX, thumbY, scrollbarX + 4, thumbY + thumbHeight, 0xFF888888);
        }

        for (net.minecraft.client.gui.components.Renderable renderable : this.renderables) {
            renderable.render(guiGraphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int winWidth = Math.min(350, this.width - 32);
        int winHeight = Math.min(280, this.height - 32);
        int winX = (this.width - winWidth) / 2;
        int winY = (this.height - winHeight) / 2;

        int listTop = winY + 49;
        int listBottom = winY + winHeight - 32;

        if (button == 0 && mouseX >= winX + 6 && mouseX <= winX + winWidth - 14
                && mouseY >= listTop && mouseY <= listBottom) {
            int clickedIndex = (int) (mouseY - listTop + scrollOffset) / ITEM_ROW_HEIGHT;
            if (clickedIndex >= 0 && clickedIndex < filteredEntries.size()) {
                EntryInfo selected = filteredEntries.get(clickedIndex);
                onSelect.accept(selected.entryValue);
                if (this.minecraft != null) {
                    this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    this.minecraft.setScreen(this.parentScreen);
                }
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            int winHeight = Math.min(280, this.height - 32);
            int listHeight = winHeight - 81;
            int totalHeight = filteredEntries.size() * ITEM_ROW_HEIGHT;
            int maxScroll = Math.max(0, totalHeight - listHeight);

            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) (scrollY * ITEM_ROW_HEIGHT)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parentScreen);
        }
    }
}
