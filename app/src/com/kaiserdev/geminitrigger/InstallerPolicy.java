package com.kaiserdev.geminitrigger;

/** Foreground, user-selected updates only. Android remains the final authority. */
final class InstallerPolicy {
    private InstallerPolicy() {}

    // https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams#setRequireUserAction(int)
    static boolean supportsDirectUpdate(int sdk, int target, long oldCode, long newCode,
                                        String installer, String targetPackage, String previousInstaller,
                                        String updateOwner) {
        if (installer == null || targetPackage == null || oldCode < 0 || newCode <= oldCode) return false;
        int minimum;
        switch (sdk) {
            case 31: case 32: minimum = 29; break;
            case 33: minimum = 30; break;
            case 34: minimum = 31; break;
            case 35: minimum = 33; break;
            case 36: minimum = 34; break;
            case 37: minimum = 35; break;
            default: return false;
        }
        if (target < minimum) return false;
        if (updateOwner != null && !installer.equals(updateOwner)) return false;
        return installer.equals(targetPackage) || installer.equals(previousInstaller) || installer.equals(updateOwner);
    }
}
