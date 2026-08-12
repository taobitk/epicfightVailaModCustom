package com.taobitk.bountifuldebug.mixin;

import io.ejekta.bountiful.content.BountifulContent;
import io.ejekta.bountiful.data.Decree;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Mixin(value = BountifulContent.class, remap = false)
public class BountifulContentMixin {

    @Shadow
    private static List<Decree> Decrees;

    @Inject(method = "getDecrees(Ljava/util/Set;)Ljava/util/Set;", at = @At("HEAD"), cancellable = true)
    private void onGetDecrees(Set<String> ids, CallbackInfoReturnable<Set<Decree>> cir) {
        System.out.println("[BountifulDebugger] Intercepted getDecrees(ids=" + ids + ")");
        if (Decrees != null && !Decrees.isEmpty()) {
            System.out.println("[BountifulDebugger] Overriding getDecrees to return ALL " + Decrees.size() + " custom decrees!");
            cir.setReturnValue(new HashSet<>(Decrees));
        } else {
            System.out.println("[BountifulDebugger] WARNING: BountifulContent.Decrees list is EMPTY!");
        }
    }
}
