package com.kaiserdev.geminitrigger;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.function.BooleanSupplier;

/** Examine controls only in the active app. Never use screen coordinates or message text. */
final class AppMicButton {
    enum Result { WAIT, ACTIVE, AMBIGUOUS, ACCEPTED, REJECTED, CHANGED }
    private final String pkg;
    private final int window;
    private final boolean live;
    private boolean geminiUi, active, ambiguous, incomplete;
    private int remaining = 180;
    private AccessibilityNodeInfo candidate;

    private AppMicButton(String pkg, int window, boolean live) {
        this.pkg = pkg;
        this.window = window;
        this.live = live;
    }

    private boolean visible(AccessibilityNodeInfo n) {
        return n != null && window == n.getWindowId() && n.getPackageName() != null
                && pkg.contentEquals(n.getPackageName()) && n.isVisibleToUser() && n.isEnabled();
    }

    private boolean matches(AccessibilityNodeInfo n) {
        if (n.isEditable() || n.isCheckable()) return false;
        String id = n.getViewIdResourceName();
        return live ? GeminiLive.button(pkg, id, n.getContentDescription())
                : AppMicPolicy.mic(id, n.getContentDescription());
    }

    // Some views put the label on a single icon child and the action on its container.
    private boolean plainButton(AccessibilityNodeInfo n) {
        if (!visible(n) || !n.isClickable() || n.isEditable() || n.isCheckable()) return false;
        String id = n.getViewIdResourceName();
        CharSequence desc = n.getContentDescription();
        if (live && n.getChildCount() == 2 && id == null && (desc == null || desc.length() == 0)) {
            return composeLiveButton(n);
        }
        if (n.getChildCount() != 1) return false;
        return matches(n) || ((desc == null || desc.length() == 0)
                && (id == null || (!live && id.endsWith("_mic_button"))));
    }

    private boolean composeLiveButton(AccessibilityNodeInfo button) {
        AccessibilityNodeInfo group = button.getParent(), container = null, label = null, role = null;
        try {
            if (!visible(group) || group.getChildCount() != 1 || group.isClickable()) return false;
            container = group.getParent();
            if (!visible(container) || container.getChildCount() != 1 || container.isClickable()) return false;
            label = button.getChild(0);
            role = button.getChild(1);
            return visible(label) && visible(role) && !label.isClickable() && !role.isClickable()
                    && !role.isEditable() && !role.isCheckable() && role.getContentDescription() == null
                    && role.getViewIdResourceName() == null && matches(label)
                    && GeminiLive.composePair(pkg, container.getViewIdResourceName(),
                            label.getContentDescription(), role.getClassName());
        } finally {
            if (group != null) group.recycle();
            if (container != null) container.recycle();
            if (label != null) label.recycle();
            if (role != null) role.recycle();
        }
    }

    // The full Gemini hierarchy on vivo exceeds the normal traversal depth.
    // Start at the dedicated composer control instead of walking the conversation.
    private boolean scanLiveContainer(AccessibilityNodeInfo root) {
        java.util.List<AccessibilityNodeInfo> controls =
                root.findAccessibilityNodeInfosByViewId(pkg + GeminiLive.COMPOSE_CONTROL);
        if (controls == null || controls.isEmpty()) return false;
        try {
            for (AccessibilityNodeInfo control : controls) {
                if (visible(control)) scan(control, null, 0);
            }
        } finally {
            for (AccessibilityNodeInfo control : controls) if (control != null) control.recycle();
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    private void scan(AccessibilityNodeInfo node, AccessibilityNodeInfo parent, int depth) {
        if (depth > 32 || --remaining < 0) { incomplete = true; return; }
        if (visible(node)) {
            String id = node.getViewIdResourceName();
            if (AppMicPolicy.geminiId(id)) geminiUi = true;
            if (AppMicPolicy.active(id, node.getContentDescription())) { active = true; return; }
            if (matches(node) && (node.isClickable() || plainButton(parent))) {
                if (candidate == null) candidate = AccessibilityNodeInfo.obtain(node);
                else if (node.isClickable() || parent == null || !parent.equals(candidate)) ambiguous = true;
            }
        }
        // Avoid walking the conversation and its attachments.
        if (node.isScrollable() && depth > 0) return;
        // The composer is normally the last child of the Gemini conversation.
        for (int i = node.getChildCount() - 1; i >= 0 && !active && !ambiguous && !incomplete; --i) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try { scan(child, node, depth + 1); }
            finally { child.recycle(); }
        }
    }

    private boolean livePanelButton(AccessibilityNodeInfo node) {
        return visible(node) && node.isClickable() && !node.isEditable() && !node.isCheckable()
                && GeminiLive.panelButton(pkg, node.getViewIdResourceName(), node.getContentDescription());
    }

    // The overlay also offers sharing the current screen in Live. Only consider
    // the dedicated voice-chat button. Never click a suggestion, a mic or a parent.
    static Result tryLivePanel(AccessibilityNodeInfo root, BooleanSupplier ready) {
        String pkg = AppMicPolicy.GOOGLE;
        if (root == null || !pkg.equals(String.valueOf(root.getPackageName()))) return Result.WAIT;
        AppMicButton match = new AppMicButton(pkg, root.getWindowId(), true);
        java.util.List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(GeminiLive.PANEL_BUTTON);
        if (nodes == null) return Result.WAIT;
        try {
            AccessibilityNodeInfo button = null;
            for (AccessibilityNodeInfo n : nodes) {
                if (!match.livePanelButton(n)) continue;
                if (button != null) return Result.AMBIGUOUS;
                button = n;
            }
            if (button == null || !button.refresh() || !match.livePanelButton(button)) return Result.WAIT;
            if (!ready.getAsBoolean()) return Result.CHANGED;
            return button.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? Result.ACCEPTED : Result.REJECTED;
        } finally {
            for (AccessibilityNodeInfo n : nodes) if (n != null) n.recycle();
        }
    }

    // Called only for a verified floaty. The panel may have a scroll container,
    // a keyboard and a separate Live control next to the standard mic button.
    static Result tryPanel(AccessibilityNodeInfo root, AppMicPolicy policy, BooleanSupplier ready) {
        String pkg = AppMicPolicy.GOOGLE;
        if (root == null || !pkg.equals(String.valueOf(root.getPackageName())) || !policy.target(pkg)) return Result.WAIT;
        AppMicButton match = new AppMicButton(pkg, root.getWindowId(), false);
        AccessibilityNodeInfo candidate = null;
        try {
            for (String id : new String[] { "assistant_robin_floaty_single_line_voice_wave_view",
                    "assistant_robin_mic_button", "assistant_robin_input_mic_button" }) {
                java.util.List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(pkg + ":id/" + id);
                if (nodes == null) continue;
                try {
                    for (AccessibilityNodeInfo n : nodes) {
                        if (!match.visible(n)) continue;
                        if (AppMicPolicy.active(n.getViewIdResourceName(), n.getContentDescription())) return Result.ACTIVE;
                        if (!n.isClickable() || n.isEditable() || n.isCheckable()
                                || !AppMicPolicy.panelMic(n.getViewIdResourceName(), n.getContentDescription())) continue;
                        if (candidate != null) return Result.AMBIGUOUS;
                        candidate = AccessibilityNodeInfo.obtain(n);
                    }
                } finally {
                    for (AccessibilityNodeInfo n : nodes) if (n != null) n.recycle();
                }
            }
            if (candidate == null || !candidate.refresh() || !match.visible(candidate)
                    || !candidate.isClickable() || candidate.isEditable() || candidate.isCheckable()
                    || !AppMicPolicy.panelMic(candidate.getViewIdResourceName(), candidate.getContentDescription()))
                return Result.WAIT;
            if (!ready.getAsBoolean() || !policy.pending()) return Result.CHANGED;
            policy.cancel();
            return candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? Result.ACCEPTED : Result.REJECTED;
        } finally {
            if (candidate != null) candidate.recycle();
        }
    }

    static Result tryOnce(AccessibilityNodeInfo root, AppMicPolicy policy, boolean live, BooleanSupplier ready) {
        if (root == null || root.getPackageName() == null) return Result.WAIT;
        String pkg = root.getPackageName().toString();
        int window = root.getWindowId();
        if (!policy.target(pkg)) return Result.WAIT;
        AppMicButton match = new AppMicButton(pkg, window, live);
        try {
            if (!live || !match.scanLiveContainer(root)) match.scan(root, null, 0);
            if (!policy.confirmed(pkg, window, match.geminiUi)) return Result.WAIT;
            if (match.active) return Result.ACTIVE;
            if (match.ambiguous) return Result.AMBIGUOUS;
            if (match.incomplete || match.candidate == null) return Result.WAIT;
            AccessibilityNodeInfo icon = match.candidate;
            if (!icon.refresh() || !match.visible(icon) || !match.matches(icon)) return Result.WAIT;
            AccessibilityNodeInfo button = icon.isClickable() ? icon : icon.getParent();
            try {
                if (button != icon && !match.plainButton(button)) return Result.WAIT;
                if (!ready.getAsBoolean() || !policy.pending()) return Result.CHANGED;
                // Consume before dispatch. Android can reject a click or replace the view synchronously.
                policy.cancel();
                return button.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? Result.ACCEPTED : Result.REJECTED;
            } finally {
                if (button != null && button != icon) button.recycle();
            }
        } finally {
            if (match.candidate != null) match.candidate.recycle();
        }
    }
}
