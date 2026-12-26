package com.krikbuzz.match.dto;

import com.krikbuzz.common.constant.CricketConstants;

public record Score(int runs, int wickets, int legalBalls, String overs, double runRate, Integer target) {

    public static Score of(int runs, int wickets, int legalBalls, Integer target) {
        int oversInt = legalBalls / CricketConstants.BALLS_PER_OVER;
        int rem = legalBalls % CricketConstants.BALLS_PER_OVER;
        String overs = oversInt + "." + rem;
        double runRate = legalBalls == 0
                ? 0.0
                : Math.round((runs * (double) CricketConstants.BALLS_PER_OVER / legalBalls) * 100.0) / 100.0;
        return new Score(runs, wickets, legalBalls, overs, runRate, target);
    }
}
