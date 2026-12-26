package com.krikbuzz.match.entity;

import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.match.dto.Score;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name = "innings")
@IdClass(Innings.InningsId.class)
public class Innings implements Serializable {

    @Id
    private String matchId;

    @Id
    private int number;

    private String battingTeam;

    private int runs = 0;

    private int wickets = 0;

    private int legalBalls = 0;

    private Integer target;

    public Innings() {
    }

    public Innings(String matchId, int number, String battingTeam, Integer target) {
        this.matchId = matchId;
        this.number = number;
        this.battingTeam = battingTeam;
        this.target = target;
    }

    public String getMatchId() {
        return matchId;
    }

    public void setMatchId(String matchId) {
        this.matchId = matchId;
    }

    public int getNumber() {
        return number;
    }

    public void setNumber(int number) {
        this.number = number;
    }

    public String getBattingTeam() {
        return battingTeam;
    }

    public void setBattingTeam(String battingTeam) {
        this.battingTeam = battingTeam;
    }

    public int getRuns() {
        return runs;
    }

    public void setRuns(int runs) {
        this.runs = runs;
    }

    public int getWickets() {
        return wickets;
    }

    public void setWickets(int wickets) {
        this.wickets = wickets;
    }

    public int getLegalBalls() {
        return legalBalls;
    }

    public void setLegalBalls(int legalBalls) {
        this.legalBalls = legalBalls;
    }

    public Integer getTarget() {
        return target;
    }

    public void setTarget(Integer target) {
        this.target = target;
    }

    public boolean isEnded() {
        return legalBalls >= CricketConstants.MAX_LEGAL_BALLS_PER_INNINGS
                || wickets >= CricketConstants.MAX_WICKETS
                || (target != null && runs >= target);
    }

    public Score toScore() {
        return Score.of(runs, wickets, legalBalls, target);
    }

    public static class InningsId implements Serializable {
        private String matchId;
        private int number;

        public InningsId() {
        }

        public InningsId(String matchId, int number) {
            this.matchId = matchId;
            this.number = number;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof InningsId that)) return false;
            return number == that.number && Objects.equals(matchId, that.matchId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(matchId, number);
        }
    }
}
