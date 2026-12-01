package npc.tools.mixin;

import net.minecraft.class_408;
import net.minecraft.class_310;
import npc.tools.NpcClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = class_408.class, remap = false)
abstract class ChatScreenMixin {
    @Inject(method = "method_44056(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true)
    private void npcTools$handle(String text, boolean history, CallbackInfo callback) {
        String command = text.strip();
        boolean alias = command.equals("/tw preview");
        if (!alias && !command.equals("/npctools") && !command.startsWith("/npctools ")) return;
        if (NpcClient.handle(alias ? "/npctools preview" : command)) {
            if (history) class_310.method_1551().field_1705.method_1743().method_1803(command);
            callback.cancel();
        }
    }
}
