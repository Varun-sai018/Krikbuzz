package com.krikbuzz.match.entity;

import com.krikbuzz.common.constant.CricketConstants;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "balls")
public class Ball {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String matchId;

    private int seq;

    private int innings;

    private int overNo;

    private int ballInOver;

    private String batter;

    private String nonStriker;

    private String bowler;

    private int runsBat = 0;

    private int extras = 0;

    private String extraType;

    private String wicketType;

    private String playerOut;

    private String commentary;

    private String commentarySource;

    private Instant createdAt = Instant.now();

    public Ball() {
    }

    public Ball(String matchId, int seq, int innings, int overNo, int ballInOver,
            String batter, String nonStriker, String bowler,
            int runsBat, int extras, String extraType, String wicketType, String playerOut) {
        this.matchId = matchId;
        this.seq = seq;
        this.innings = innings;
        this.overNo = overNo;
        this.ballInOver = ballInOver;
        this.batter = batter;
        this.nonStriker = nonStriker;
        this.bowler = bowler;
        this.runsBat = runsBat;
        this.extras = extras;
        this.extraType = extraType;
        this.wicketType = wicketType;
        this.playerOut = playerOut;
    }

    public Long getId() {
        return id;
    }

    public String getMatchId() {
        return matchId;
    }

    public void setMatchId(String matchId) {
        this.matchId = matchId;
    }

    public int getSeq() {
        return seq;
    }

    public void setSeq(int seq) {
        this.seq = seq;
    }

    public int getInnings() {
        return innings;
    }

    public void setInnings(int innings) {
        this.innings = innings;
    }

    public int getOverNo() {
        return overNo;
    }

    public void setOverNo(int overNo) {
        this.overNo = overNo;
    }

    public int getBallInOver() {
        return ballInOver;
    }

    public void setBallInOver(int ballInOver) {
        this.ballInOver = ballInOver;
    }

    public String getBatter() {
        return batter;
    }

    public void setBatter(String batter) {
        this.batter = batter;
    }

    public String getNonStriker() {
        return nonStriker;
    }

    public void setNonStriker(String nonStriker) {
        this.nonStriker = nonStriker;
    }

    public String getBowler() {
        return bowler;
    }

    public void setBowler(String bowler) {
        this.bowler = bowler;
    }

    public int getRunsBat() {
        return runsBat;
    }

    public void setRunsBat(int runsBat) {
        this.runsBat = runsBat;
    }

    public int getExtras() {
        return extras;
    }

    public void setExtras(int extras) {
        this.extras = extras;
    }

    public String getExtraType() {
        return extraType;
    }

    public void setExtraType(String extraType) {
        this.extraType = extraType;
    }

    public String getWicketType() {
        return wicketType;
    }

    public void setWicketType(String wicketType) {
        this.wicketType = wicketType;
    }

    public String getPlayerOut() {
        return playerOut;
    }

    public void setPlayerOut(String playerOut) {
        this.playerOut = playerOut;
    }

    public String getCommentary() {
        return commentary;
    }

    public void setCommentary(String commentary) {
        this.commentary = commentary;
    }

    public String getCommentarySource() {
        return commentarySource;
    }

    public void setCommentarySource(String commentarySource) {
        this.commentarySource = commentarySource;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isLegal() {
        return isLegalDelivery(extraType);
    }

    public static boolean isLegalDelivery(String extraType) {
        return extraType == null
                || (!CricketConstants.EXTRA_WIDE.equals(extraType)
                        && !CricketConstants.EXTRA_NO_BALL.equals(extraType));
    }
}
