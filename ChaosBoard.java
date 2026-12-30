package chatchaos;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Shows the challenges board on the right side of the screen. */
public class ChaosBoard implements ClientModInitializer {
    private static final Identifier TEXTURE =
            Identifier.fromNamespaceAndPath("chatchaos", "textures/gui/board.png");
    private static final int IMAGE_WIDTH = 734;
    private static final int IMAGE_HEIGHT = 864;
    /** how much of the screen height the board takes (0.8 = 80%) */
    private static final float SIZE = 0.8f;

    @Override
    public void onInitializeClient() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("chatchaos", "board"), (graphics, delta) -> {
            int height = Math.round(graphics.guiHeight() * SIZE);
            int width = height * IMAGE_WIDTH / IMAGE_HEIGHT;
            int x = graphics.guiWidth() - width - 4;
            int y = (graphics.guiHeight() - height) / 2;
            graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0, 0, width, height, width, height);
        });
    }
}
