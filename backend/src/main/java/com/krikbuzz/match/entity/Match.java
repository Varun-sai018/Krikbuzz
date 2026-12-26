package com.krikbuzz.match.entity;

import com.krikbuzz.common.constant.CricketConstants;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "matches")
public class Match {

    @Id
    private String id;

    @Column(name = "team_a", nullable = false)
    private String teamA;

    @Column(name = "team_b", nullable = false)
    private String teamB;

    private String status = CricketConstants.MATCH_STATUS_LIVE;

    private int currentInnings = 1;

    private int lastSeq = 0;

    public Match() {
    }

    public Match(String id, String teamA, String teamB) {
        this.id = id;
        this.teamA = teamA;
        this.teamB = teamB;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTeamA() {
        return teamA;
    }

    public void setTeamA(String teamA) {
        this.teamA = teamA;
    }

    public String getTeamB() {
        return teamB;
    }

    public void setTeamB(String teamB) {
        this.teamB = teamB;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getCurrentInnings() {
        return currentInnings;
    }

    public void setCurrentInnings(int currentInnings) {
        this.currentInnings = currentInnings;
    }

    public int getLastSeq() {
        return lastSeq;
    }

    public void setLastSeq(int lastSeq) {
        this.lastSeq = lastSeq;
    }
}
