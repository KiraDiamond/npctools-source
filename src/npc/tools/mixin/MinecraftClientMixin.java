package npc.tools.mixin;

import net.minecraft.class_310;
import npc.tools.NpcScreen;
import npc.tools.NpcTools;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = class_310.class, remap = false)
abstract class MinecraftClientMixin {
    @Unique private boolean npcTools$f8Pressed;

    @Inject(method = "method_1574()V", at = @At("TAIL"))
    private void npcTools$openImporter(CallbackInfo callback) {
        var client = (class_310) (Object) this;
        boolean pressed = GLFW.glfwGetKey(client.method_22683().method_4490(), GLFW.GLFW_KEY_F8) == GLFW.GLFW_PRESS;
        if (pressed && !npcTools$f8Pressed && client.field_1687 != null && client.field_1755 == null) {
            client.method_1507(new NpcScreen());
        }
        npcTools$f8Pressed = pressed;
    }

    @Inject(method = "method_1536()Z", at = @At("HEAD"), cancellable = true)
    private void npcTools$selectNpc(CallbackInfoReturnable<Boolean> callback) {
        if (NpcTools.attack((class_310) (Object) this)) callback.setReturnValue(false);
    }

    @Inject(method = "method_1583()V", at = @At("HEAD"), cancellable = true)
    private void npcTools$useNpcTool(CallbackInfo callback) {
        if (NpcTools.use((class_310) (Object) this)) callback.cancel();
    }
}
