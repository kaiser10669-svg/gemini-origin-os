package com.kaiserdev.geminitrigger;

import java.util.ArrayList;
import java.util.List;

public final class SetupPlanTest {
    private static void expect(boolean b, String msg) { if (!b) throw new AssertionError(msg); }

    public static void main(String[] args) {
        int system = SetupPlan.Step.POWER.bit | SetupPlan.Step.GOOGLE.bit;
        int all = 0;
        for (SetupPlan.Step step : SetupPlan.Step.values()) {
            expect(Integer.bitCount(step.bit)==1 && (all & step.bit)==0, "disjoint controls");
            all |= step.bit;
        }
        try {
            new SetupPlan(all+1);
            throw new AssertionError("unknown bit accepted");
        } catch (IllegalArgumentException expected) {}
        try {
            new SetupPlan(0).run(s -> { throw new AssertionError("empty plan executed"); });
            throw new AssertionError("empty plan accepted");
        } catch (IllegalStateException expected) {}
        for (int mask=1;mask<=all;mask++) {
            SetupPlan plan=new SetupPlan(mask);
            List<SetupPlan.Step> dispatched=new ArrayList<>();
            plan.run(dispatched::add);
            expect(dispatched.size()==Integer.bitCount(mask) && plan.size()==dispatched.size(), "count");
            for (SetupPlan.Step step : SetupPlan.Step.values()) {
                expect(dispatched.contains(step)==((mask & step.bit)!=0), "unselected "+step);
            }
            expect(!plan.needsSecure(true),"previous grant");
            expect(plan.needsSecure(false)==(dispatched.contains(SetupPlan.Step.GESTURES)
                    && !dispatched.contains(SetupPlan.Step.SECURE)),"no implicit permission");
            if (plan.has(SetupPlan.Step.SECURE)) expect(dispatched.get(0)==SetupPlan.Step.SECURE,"order");
            for (int prev : new int[]{0,64,128,192}) {
                int repair = plan.restoreMask(prev);
                if (plan.has(SetupPlan.Step.SECURE) || (mask & system)!=0)
                    expect(repair==(mask & system),"no indirect changes");
                else expect(repair==prev, "keep unrelated existing repairs");
            }
        }
        System.out.println("PASS "+all+" action subsets, empty/unknown, dependency and future repair policy");
    }
}
