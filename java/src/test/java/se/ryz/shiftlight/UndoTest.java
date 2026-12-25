// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import org.junit.jupiter.api.Test;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UndoTest {

    private static Effect effect(int start, int end) {
        Effect e = new Effect();
        e.leds.add(0);
        e.startRpm = start;
        e.endRpm = end;
        return e;
    }

    @Test
    void undoAndRedoAddingAnEffect() {
        AppModel model = new AppModel();
        int before = model.project().effects.size();
        assertFalse(model.canUndo());

        model.project().effects.add(effect(1000, 2000));
        model.fireProjectChanged(true);
        assertTrue(model.canUndo());
        assertTrue(model.isDirty());

        model.undo();
        assertEquals(before, model.project().effects.size());
        assertFalse(model.isDirty(), "back to the state as opened");
        assertTrue(model.canRedo());

        model.redo();
        assertEquals(before + 1, model.project().effects.size());
        assertEquals(1000, model.project().effects.get(before).startRpm);
    }

    @Test
    void aDragIsOneUndoStep() {
        AppModel model = new AppModel();
        Effect e = model.project().effects.get(0);
        int original = e.startRpm;

        model.beginEdit();
        for (int i = 1; i <= 10; i++) {
            e.startRpm = original + i * 50;
            model.fireProjectChanged(false);
        }
        assertFalse(model.canUndo(), "no undo in the middle of a drag");
        model.endEdit();

        model.undo();
        assertEquals(original, model.project().effects.get(0).startRpm);
        assertFalse(model.canUndo(), "the whole drag was a single step");
    }

    @Test
    void clickWithoutChangeIsNoUndoStep() {
        AppModel model = new AppModel();
        model.beginEdit();
        model.endEdit();
        model.fireProjectChanged(false);
        assertFalse(model.canUndo());
    }

    @Test
    void newChangeClearsRedo() {
        AppModel model = new AppModel();
        model.project().effects.add(effect(100, 200));
        model.fireProjectChanged(true);
        model.undo();
        assertTrue(model.canRedo());
        model.project().effects.add(effect(300, 400));
        model.fireProjectChanged(true);
        assertFalse(model.canRedo());
    }

    @Test
    void undoDeletingALedRestoresItsEffects() {
        AppModel model = new AppModel();
        int leds = model.project().leds.size();
        model.ledsRenumbered(model.project().removeLed(0));
        assertFalse(model.project().effects.get(0).leds.contains(4), "LED 5 moved down to index 3");

        model.undo();
        assertEquals(leds, model.project().leds.size());
        assertTrue(model.project().effects.get(0).leds.contains(4));
    }

    @Test
    void undoShorterWelcomeDurationRestoresCutEffects() {
        AppModel model = new AppModel();
        model.setMode(AppModel.Mode.WELCOME);
        int end = model.project().welcomeEffects.get(2).endRpm;
        model.setWelcomeDuration(1500);
        assertEquals(1500, model.project().welcomeEffects.get(2).endRpm);

        model.undo();
        assertEquals(3000, model.project().welcomeDurationMs);
        assertEquals(end, model.project().welcomeEffects.get(2).endRpm);
    }

    @Test
    void undoKeepsTheSelectedRowAndProjectObject() {
        AppModel model = new AppModel();
        Project project = model.project();
        model.selectEffect(model.effects().get(1));
        model.effects().get(1).endColor = Color.MAGENTA;
        model.fireProjectChanged(false);

        model.undo();
        assertSame(project, model.project());
        assertSame(model.effects().get(1), model.selectedEffect());
        assertEquals(new Color(255, 220, 0), model.selectedEffect().endColor);
    }

    @Test
    void savingMarksTheCurrentStateClean() {
        AppModel model = new AppModel();
        model.project().effects.add(effect(100, 200));
        model.fireProjectChanged(true);
        model.markSaved();
        assertFalse(model.isDirty());
        model.undo();
        assertTrue(model.isDirty(), "differs from what was saved");
        model.redo();
        assertFalse(model.isDirty());
    }

    @Test
    void historyIsLimited() {
        AppModel model = new AppModel();
        for (int i = 0; i < AppModel.MAX_UNDO + 20; i++) {
            model.project().leds.get(0).x = 1000 + i;
            model.fireProjectChanged(false);
        }
        int steps = 0;
        while (model.canUndo()) {
            model.undo();
            steps++;
        }
        assertEquals(AppModel.MAX_UNDO, steps);
    }
}
