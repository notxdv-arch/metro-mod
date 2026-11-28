package th.metro.core;

/** A 60-month development plan with measurable targets, evaluated when it ends. */
public final class FiveYearPlan {
    public final int startMonth;
    public final double popTarget, gdpTarget, employmentTarget, satisfactionTarget;
    public final int stageTarget;
    public double lastScore = -1;
    public boolean finished;

    public FiveYearPlan(int startMonth, double popTarget, double gdpTarget, double employmentTarget,
                        double satisfactionTarget, int stageTarget) {
        this.startMonth = startMonth;
        this.popTarget = popTarget;
        this.gdpTarget = gdpTarget;
        this.employmentTarget = employmentTarget;
        this.satisfactionTarget = satisfactionTarget;
        this.stageTarget = stageTarget;
    }

    public int endMonth() {
        return startMonth + 60;
    }

    /** 0..1 average attainment of all targets. */
    public double score(CitySim s) {
        double a = Math.min(1, s.pop / popTarget);
        double b = Math.min(1, s.gdp / gdpTarget);
        double c = Math.min(1, s.employmentRate * 100 / employmentTarget);
        double d = Math.min(1, s.satisfaction / satisfactionTarget);
        double e = Math.min(1, (double) s.stage / stageTarget);
        return (a + b + c + d + e) / 5.0;
    }
}
