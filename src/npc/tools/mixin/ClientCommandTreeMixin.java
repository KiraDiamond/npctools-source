package npc.tools.mixin;

import net.minecraft.class_2641;
import net.minecraft.class_634;
import npc.tools.NpcCommandTree;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = class_634.class, remap = false)
abstract class ClientCommandTreeMixin {
    @Inject(method = "method_11145(Lnet/minecraft/class_2641;)V", at = @At("TAIL"))
    private void npcTools$addSuggestions(class_2641 packet, CallbackInfo callback) {
        NpcCommandTree.addSuggestions(((class_634) (Object) this).method_2886());
    }
}
