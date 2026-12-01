package dev.famjam.radiofm.fabric.mixin;

import dev.famjam.radiofm.ClientEventHandlers;
import net.minecraft.client.MouseHandler;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** RU: у Fabric API нет событий мыши в мире, только в окнах | US: Fabric API has mouse events for screens only, not in the world */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {

    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void radiofm$onPress(long window, int button, int action, int modifiers, CallbackInfo ci) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && action == GLFW.GLFW_PRESS && ClientEventHandlers.onRightMousePress()) {
            ci.cancel();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void radiofm$onScroll(long window, double deltaX, double deltaY, CallbackInfo ci) {
        if (ClientEventHandlers.onScroll(deltaY)) {
            ci.cancel(); // RU: иначе сменится слот | US: or the hotbar slot changes too
        }
    }
}
