package co.goop.mediaplayer.ui;

/**
 * One float that chases a target, framerate-independent.
 *
 * Every hover fade, sliding knob and panel entrance in this package is one of
 * these. Kept deliberately tiny: the value is read during render, so it must cost
 * nothing and must never allocate.
 */
public final class Anim {

    private float value;
    private boolean seeded;
    private boolean up;
    private long lastNs = System.nanoTime();

    /**
     * Starts wherever its first target is, so the first frame shows the state as it is.
     *
     * The menu is rebuilt on every open and a module's settings on every expand, and
     * these used to start at 0: every switch that was already on slid on again each
     * time, which reads as the click having turned them on. Found by opening the menu
     * with features enabled and watching the column of knobs travel.
     */
    public Anim() {
    }

    /** Starts at {@code initial}, for something that should visibly move on first show. */
    public Anim(float initial) {
        this.value = this.from = this.goal = initial;
        this.seeded = true;
    }

    /**
     * Step toward {@code target} and return the new value.
     *
     * Exact exponential decay, not {@code value += (target - value) * dt * speed}. That
     * Euler step is only right at high frame rates: at the 30 fps an unfocused game runs
     * at it moved about 30% further per second than at 240, so hovers felt different
     * depending on focus. It also makes the result independent of how often this is
     * called, so stepping it from a click handler as well as from render changes nothing.
     *
     * The delta is capped: alt-tabbing away for a minute would otherwise come back
     * with dt so large that everything snaps, losing the animation entirely on the
     * one frame a person is actually looking at.
     */
    public float to(float target, float speed) {
        long now = System.nanoTime();
        if (!seeded) {
            seeded = true;
            lastNs = now;
            value = target;
            return value;
        }
        float dt = Math.min((now - lastNs) / 1e9f, 0.1f);
        lastNs = now;
        // The Animations setting, applied here once for every hover, knob and fade.
        float scale = Theme.motionScale();
        if (scale <= 0f) {
            if (target > value) up = true;
            else if (target < value) up = false;
            value = target;
            return value;
        }
        speed /= scale;
        // Remember which way it is travelling. It only changes when the target is on the
        // other side of the value, so calling this twice a frame cannot flip it back.
        if (target > value) up = true;
        else if (target < value) up = false;
        value = target + (value - target) * (float) Math.exp(-dt * speed);
        if (Math.abs(target - value) < 0.001f) value = target;
        return value;
    }

    /**
     * Move to {@code target} over a fixed {@code ms}, strong ease-out, restarting from
     * wherever it is whenever the target changes.
     *
     * For things that travel a distance - the scroll, a module body opening - where
     * {@link #to}'s decay was the wrong shape. It covers the same fraction of any
     * distance per frame, so a 400-unit body spent its last third of a second creeping
     * the final few units into place, and the list read as lagging behind the click.
     * This starts faster and is simply done at {@code ms}.
     *
     * Two values given the same new target delta in the same moment stay in exact
     * proportion the whole way, which is what keeps the clicked row still in the browser.
     * Do not mix with {@link #to} on one instance.
     */
    public float glide(float target, float ms) {
        long now = System.nanoTime();
        if (!seeded) {
            seeded = true;
            value = from = goal = target;
            return value;
        }
        if (target != goal) {
            from = value;
            goal = target;
            startNs = now;
        }
        ms *= Theme.motionScale();
        if (ms <= 0f) {
            value = goal;
            return value;
        }
        float t = (now - startNs) / 1e6f / ms;
        value = t >= 1f ? goal : from + (goal - from) * outQuint(t);
        return value;
    }

    private float from, goal;
    private long startNs;

    public float value() {
        return value;
    }

    /**
     * Whether the last move was toward a higher value: a hover that is arriving rather than
     * leaving. Stays true once it has landed, so read it together with {@link #value()}.
     * Lets an effect play on the way in only, such as the shine across a button.
     */
    public boolean rising() {
        return up;
    }

    public void set(float v) {
        value = from = goal = v;
        seeded = true;
    }

    /**
     * Strong ease-out for things with a fixed duration (toasts, alerts): fast off the
     * mark, long gentle landing. The start is the moment someone is watching, so it must
     * not be the slow part.
     */
    public static float outQuint(float t) {
        t = Math.max(0f, Math.min(1f, t));
        float u = 1f - t;
        return 1f - u * u * u * u * u;
    }

    /** The softer ease-out, for leaving: an exit should be quieter than the arrival. */
    public static float outCubic(float t) {
        t = Math.max(0f, Math.min(1f, t));
        float u = 1f - t;
        return 1f - u * u * u;
    }

    /** Symmetric ease, for cross-fades where neither end is the moment being watched (a theme change). */
    public static float inOutCubic(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t < .5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    /**
     * Progress of something that started at {@code startNs} and lasts {@code ms}, already
     * scaled by the Animations setting: 1 at once when animations are off.
     */
    public static float since(long startNs, float ms) {
        ms *= Theme.motionScale();
        if (ms <= 0f) return 1f;
        return Math.max(0f, Math.min(1f, (System.nanoTime() - startNs) / 1e6f / ms));
    }

    /** Ease-out that runs a few percent past 1 and settles back: a landing, kept small. */
    public static float outBack(float t) {
        t = Math.max(0f, Math.min(1f, t));
        float c = 1.2f, u = t - 1f;
        return 1f + (c + 1f) * u * u * u + c * u * u;
    }
}
