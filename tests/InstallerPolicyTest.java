package com.kaiserdev.geminitrigger;

public class InstallerPolicyTest {
    private static void test(boolean expected, int sdk, int target, long old, long next,
                             String name, String previousInstaller, String owner) {
        if (expected != InstallerPolicy.supportsDirectUpdate(sdk, target, old, next, "kai",
                name, previousInstaller, owner)) throw new AssertionError(sdk + " " + name + " " + target);
    }
    public static void main(String[] args) {
        int[] minimum = {29,29,30,31,33,34,35};
        for (int i=0; i<minimum.length; i++) {
            test(true, 31+i, minimum[i], 2, 3, "demo", "kai", null);
            test(false, 31+i, minimum[i]-1, 2, 3, "demo", "kai", null);
        }
        test(false,30,35,1,2,"demo","kai",null);
        test(false,38,38,1,2,"demo","kai",null);
        test(false,36,35,-1,2,"demo","kai",null);
        test(false,36,35,2,2,"demo","kai",null);
        test(false,36,35,4,2,"demo","kai",null);
        test(false,36,35,1,2,"demo",null,null);
        test(false,36,35,1,2,"demo","other",null);
        test(false,36,35,1,2,"demo","kai","other");
        test(true,36,35,1,2,"demo",null,"kai");
        test(true,36,34,1,2,"kai",null,null);
        test(false,37,34,1,2,"kai",null,null);
        test(false,36,34,1,2,"kai","kai","other");
        System.out.println("26 update eligibility checks passed");
    }
}
