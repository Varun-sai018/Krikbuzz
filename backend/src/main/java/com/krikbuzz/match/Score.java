package com.krikbuzz.match;

public record Score(int runs, int wickets, int legalBalls, String overs, double runRate, Integer target) {
    public static Score of(int runs, int wickets, int legalBalls, Integer target) {
        int oversInt = legalBalls / 6;
        int rem = legalBalls % 6;
        String overs = oversInt + "." + rem;
        double runRate = legalBalls == 0 ? 0.0 : Math.round((runs * 6.0 / legalBalls) * 100.0) / 100.0;
        return new Score(runs, wickets, legalBalls, overs, runRate, target);
    }
}
