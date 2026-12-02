/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.xavier.stein.chat.CountWrap;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiUtilRenderComponents;
import net.minecraft.util.IChatComponent;

import org.spongepowered.asm.mixin.Mixin;

import java.util.List;

/**
 * The chat's wrapping of a message into rows: a stacked message's count never ends up alone on the
 * last row ({@link CountWrap}). Only the rows of Chat's messages with a count change; everything
 * else gets the game's rows untouched.
 */
@Mixin(GuiUtilRenderComponents.class)
abstract class SplitTextMixin {

    @WrapMethod(
            method =
                    "splitText(Lnet/minecraft/util/IChatComponent;ILnet/minecraft/client/gui/FontRenderer;ZZ)Ljava/util/List;")
    private static List<IChatComponent> steinchat$keepCount(
            IChatComponent message,
            int width,
            FontRenderer font,
            boolean trimSpaces,
            boolean forceColor,
            Operation<List<IChatComponent>> original) {
        List<IChatComponent> rows = original.call(message, width, font, trimSpaces, forceColor);
        IChatComponent again = CountWrap.rewrap(message, rows);
        return again == null ? rows : original.call(again, width, font, trimSpaces, forceColor);
    }
}
