// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import com.google.gson.JsonObject;

import java.io.File;
import java.text.DecimalFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Application state shared by all views, with change notification.
 *
 * <p>The editor works in one of two modes. In {@link Mode#SHIFT_LIGHT} the effects and the
 * simulator axis are in RPM (0–9999). In {@link Mode#WELCOME} they are the welcome pattern played
 * at power on, and the axis is time in milliseconds (0 to the welcome duration). The "position" is
 * the simulator value on that axis.
 */
public class AppModel {

    public enum Mode { SHIFT_LIGHT, WELCOME }

    public interface Listener {
        /** structural = LEDs or effects added, removed or reordered; otherwise values changed. */
        default void projectChanged(boolean structural) {
        }

        default void ledSelectionChanged() {
        }

        default void effectSelectionChanged() {
        }

        /** The simulator position (RPM or welcome time) changed. */
        default void positionChanged() {
        }

        /** The mode or the welcome duration changed, so the axis is different. */
        default void axisChanged() {
        }

        /** Undo or redo became available or unavailable. */
        default void undoStateChanged() {
        }
    }

    /** Undo steps kept; older ones are dropped. */
    static final int MAX_UNDO = 200;

    private final List<Listener> listeners = new ArrayList<>();
    private Project project = Project.createDefault();
    private File file;
    private boolean dirty;

    // Undo history: snapshots of the whole project (ProjectIO JSON). Projects are small, so this is
    // simpler and safer than undoing each kind of edit separately.
    private final Deque<JsonObject> undoStack = new ArrayDeque<>();
    private final Deque<JsonObject> redoStack = new ArrayDeque<>();
    /** The project as of the last undo step. */
    private JsonObject committed;
    /** The project as last saved or opened. */
    private JsonObject saved;
    /** Greater than 0 during a drag: its changes become one undo step when it ends. */
    private int editDepth;
    private final Set<Integer> selectedLeds = new TreeSet<>();
    private Effect selectedEffect;
    private Mode mode = Mode.SHIFT_LIGHT;
    private int rpm;
    private int welcomeMs;

    public void addListener(Listener l) {
        listeners.add(l);
    }

    public Project project() {
        return project;
    }

    public AppModel() {
        resetHistory();
    }

    public void setProject(Project project, File file) {
        this.project = project;
        this.file = file;
        this.dirty = false;
        editDepth = 0;
        resetHistory();
        selectedLeds.clear();
        selectedEffect = null;
        welcomeMs = Math.min(welcomeMs, project.welcomeDurationMs);
        listeners.forEach(Listener::axisChanged);
        listeners.forEach(l -> l.projectChanged(true));
        listeners.forEach(Listener::ledSelectionChanged);
        listeners.forEach(Listener::effectSelectionChanged);
        listeners.forEach(Listener::positionChanged);
    }

    public File file() {
        return file;
    }

    public void setFile(File file) {
        this.file = file;
    }

    public boolean isDirty() {
        return dirty;
    }

    /** Call after saving: the current project is what is on disk. */
    public void markSaved() {
        checkpoint();
        saved = committed;
        dirty = false;
        listeners.forEach(l -> l.projectChanged(false));
    }

    /**
     * Call after changing the project. Outside a drag this records an undo step, if the project
     * actually changed.
     */
    public void fireProjectChanged(boolean structural) {
        dirty = true;
        if (selectedEffect != null && !effects().contains(selectedEffect)) {
            selectedEffect = null;
            listeners.forEach(Listener::effectSelectionChanged);
        }
        if (editDepth == 0) {
            checkpoint();
        }
        listeners.forEach(l -> l.projectChanged(structural));
    }

    // ---- Undo and redo ----

    /** Starts a drag: changes until {@link #endEdit()} become a single undo step. */
    public void beginEdit() {
        editDepth++;
    }

    public void endEdit() {
        if (editDepth == 0) {
            return;
        }
        editDepth--;
        if (editDepth == 0 && checkpoint()) {
            listeners.forEach(l -> l.projectChanged(false));
        }
    }

    public boolean canUndo() {
        return !undoStack.isEmpty() && editDepth == 0;
    }

    public boolean canRedo() {
        return !redoStack.isEmpty() && editDepth == 0;
    }

    public void undo() {
        if (canUndo()) {
            redoStack.push(committed);
            restore(undoStack.pop());
        }
    }

    public void redo() {
        if (canRedo()) {
            undoStack.push(committed);
            restore(redoStack.pop());
        }
    }

    private void resetHistory() {
        undoStack.clear();
        redoStack.clear();
        committed = ProjectIO.toJson(project);
        saved = committed;
        listeners.forEach(Listener::undoStateChanged);
    }

    /** Records an undo step if the project differs from the last one. Returns true if it did. */
    private boolean checkpoint() {
        JsonObject now = ProjectIO.toJson(project);
        if (now.equals(committed)) {
            return false;
        }
        undoStack.push(committed);
        while (undoStack.size() > MAX_UNDO) {
            undoStack.removeLast();
        }
        redoStack.clear();
        committed = now;
        dirty = !committed.equals(saved);
        listeners.forEach(Listener::undoStateChanged);
        return true;
    }

    /** Puts the project back to a snapshot, keeping the same Project object and, where possible, the selection. */
    private void restore(JsonObject snapshot) {
        int selectedIndex = selectedEffect == null ? -1 : effects().indexOf(selectedEffect);
        Project restored = ProjectIO.fromJson(snapshot);
        project.leds.clear();
        project.leds.addAll(restored.leds);
        project.effects.clear();
        project.effects.addAll(restored.effects);
        project.welcomeEffects.clear();
        project.welcomeEffects.addAll(restored.welcomeEffects);
        project.welcomeDurationMs = restored.welcomeDurationMs;
        committed = snapshot;
        dirty = !committed.equals(saved);

        selectedLeds.removeIf(i -> i >= project.leds.size());
        selectedEffect = selectedIndex >= 0 && selectedIndex < effects().size() ? effects().get(selectedIndex) : null;
        welcomeMs = Math.min(welcomeMs, project.welcomeDurationMs);

        listeners.forEach(Listener::axisChanged);
        listeners.forEach(l -> l.projectChanged(true));
        listeners.forEach(Listener::ledSelectionChanged);
        listeners.forEach(Listener::effectSelectionChanged);
        listeners.forEach(Listener::positionChanged);
        listeners.forEach(Listener::undoStateChanged);
    }

    /** Call after Project.removeLed/moveLed with the returned index map. */
    public void ledsRenumbered(int[] map) {
        Set<Integer> remapped = Project.remap(selectedLeds, map);
        selectedLeds.clear();
        selectedLeds.addAll(remapped);
        fireProjectChanged(true);
        listeners.forEach(Listener::ledSelectionChanged);
    }

    // ---- Mode and axis ----

    public Mode mode() {
        return mode;
    }

    public boolean isWelcome() {
        return mode == Mode.WELCOME;
    }

    public void setMode(Mode mode) {
        if (mode == this.mode) {
            return;
        }
        this.mode = mode;
        selectedEffect = null;
        listeners.forEach(Listener::axisChanged);
        listeners.forEach(l -> l.projectChanged(true));
        listeners.forEach(Listener::effectSelectionChanged);
        listeners.forEach(Listener::positionChanged);
    }

    /** The effects being edited: shift light or welcome pattern. */
    public List<Effect> effects() {
        return isWelcome() ? project.welcomeEffects : project.effects;
    }

    /** End of the axis: 9999 RPM, or the welcome duration in ms (at least 100 so the axis has a size). */
    public int axisMax() {
        return isWelcome() ? Math.max(100, project.welcomeDurationMs) : Effect.MAX_RPM;
    }

    /** Snapping step when dragging on the timeline. */
    public int snapStep() {
        return isWelcome() ? 100 : 50;
    }

    /** Snapping step with Alt held. */
    public int fineStep() {
        return isWelcome() ? 10 : 1;
    }

    /** Changes the welcome duration; welcome effects are cut to fit. */
    public void setWelcomeDuration(int ms) {
        ms = Math.max(0, Math.min(Project.MAX_WELCOME_MS, ms));
        if (ms == project.welcomeDurationMs) {
            return;
        }
        project.welcomeDurationMs = ms;
        for (Effect e : project.welcomeEffects) {
            e.endRpm = Math.min(e.endRpm, ms);
            e.startRpm = Math.min(e.startRpm, e.endRpm);
        }
        welcomeMs = Math.min(welcomeMs, ms);
        listeners.forEach(Listener::axisChanged);
        fireProjectChanged(false);
        listeners.forEach(Listener::positionChanged);
    }

    /** A value on the current axis, e.g. "4500 rpm" or "1.2 s". */
    public String format(int value) {
        return isWelcome() ? seconds(value) + " s" : value + " rpm";
    }

    public String formatRange(int from, int to) {
        return isWelcome() ? seconds(from) + "–" + seconds(to) + " s" : from + "–" + to + " rpm";
    }

    /** Seconds with one or two decimals in the user's locale, e.g. "1.5" or "1,25". */
    public static String seconds(int ms) {
        return new DecimalFormat("0.0#").format(ms / 1000.0);
    }

    /** Seconds for axis labels, without a trailing zero: "1", "1.5". */
    public static String secondsShort(int ms) {
        return new DecimalFormat("0.#").format(ms / 1000.0);
    }

    // ---- Selection ----

    public Set<Integer> selectedLeds() {
        return selectedLeds;
    }

    public void toggleLed(int index) {
        if (!selectedLeds.remove(index)) {
            selectedLeds.add(index);
        }
        listeners.forEach(Listener::ledSelectionChanged);
    }

    public void setSelectedLeds(Collection<Integer> leds) {
        selectedLeds.clear();
        selectedLeds.addAll(leds);
        listeners.forEach(Listener::ledSelectionChanged);
    }

    public Effect selectedEffect() {
        return selectedEffect;
    }

    /** Selects an effect row; its LEDs become the LED selection so they can be edited. */
    public void selectEffect(Effect effect) {
        if (effect == selectedEffect) {
            return;
        }
        selectedEffect = effect;
        if (effect != null) {
            setSelectedLeds(effect.leds);
        }
        listeners.forEach(Listener::effectSelectionChanged);
    }

    // ---- Simulator position ----

    /** Simulator RPM, or time in the welcome pattern in ms. */
    public int position() {
        return isWelcome() ? welcomeMs : rpm;
    }

    public void setPosition(int value) {
        value = Math.max(0, Math.min(isWelcome() ? project.welcomeDurationMs : Effect.MAX_RPM, value));
        if (value != position()) {
            if (isWelcome()) {
                welcomeMs = value;
            } else {
                rpm = value;
            }
            listeners.forEach(Listener::positionChanged);
        }
    }
}
