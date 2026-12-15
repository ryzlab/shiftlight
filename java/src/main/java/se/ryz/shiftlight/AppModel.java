package se.ryz.shiftlight;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Application state shared by all views, with change notification. */
public class AppModel {

    public interface Listener {
        /** structural = LEDs or effects added, removed or reordered; otherwise values changed. */
        default void projectChanged(boolean structural) {
        }

        default void ledSelectionChanged() {
        }

        default void effectSelectionChanged() {
        }

        default void rpmChanged() {
        }
    }

    private final List<Listener> listeners = new ArrayList<>();
    private Project project = Project.createDefault();
    private File file;
    private boolean dirty;
    private final Set<Integer> selectedLeds = new TreeSet<>();
    private Effect selectedEffect;
    private int rpm;

    public void addListener(Listener l) {
        listeners.add(l);
    }

    public Project project() {
        return project;
    }

    public void setProject(Project project, File file) {
        this.project = project;
        this.file = file;
        this.dirty = false;
        selectedLeds.clear();
        selectedEffect = null;
        listeners.forEach(l -> l.projectChanged(true));
        listeners.forEach(Listener::ledSelectionChanged);
        listeners.forEach(Listener::effectSelectionChanged);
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

    public void setDirty(boolean dirty) {
        this.dirty = dirty;
        listeners.forEach(l -> l.projectChanged(false));
    }

    public void fireProjectChanged(boolean structural) {
        dirty = true;
        if (selectedEffect != null && !project.effects.contains(selectedEffect)) {
            selectedEffect = null;
            listeners.forEach(Listener::effectSelectionChanged);
        }
        listeners.forEach(l -> l.projectChanged(structural));
    }

    /** Call after Project.removeLed/moveLed with the returned index map. */
    public void ledsRenumbered(int[] map) {
        Set<Integer> remapped = Project.remap(selectedLeds, map);
        selectedLeds.clear();
        selectedLeds.addAll(remapped);
        fireProjectChanged(true);
        listeners.forEach(Listener::ledSelectionChanged);
    }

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

    public int rpm() {
        return rpm;
    }

    public void setRpm(int rpm) {
        rpm = Math.max(0, Math.min(Effect.MAX_RPM, rpm));
        if (rpm != this.rpm) {
            this.rpm = rpm;
            listeners.forEach(Listener::rpmChanged);
        }
    }
}
