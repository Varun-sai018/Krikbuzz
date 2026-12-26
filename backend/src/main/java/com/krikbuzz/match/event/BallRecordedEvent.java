package com.krikbuzz.match.event;

import com.krikbuzz.match.dto.BallDto;
import org.springframework.context.ApplicationEvent;

public class BallRecordedEvent extends ApplicationEvent {

    private final BallDto ballDto;
    private final boolean leaderboardUpdated;
    private final boolean inningsEnded;

    public BallRecordedEvent(Object source, BallDto ballDto, boolean leaderboardUpdated) {
        this(source, ballDto, leaderboardUpdated, false);
    }

    public BallRecordedEvent(Object source, BallDto ballDto, boolean leaderboardUpdated, boolean inningsEnded) {
        super(source);
        this.ballDto = ballDto;
        this.leaderboardUpdated = leaderboardUpdated;
        this.inningsEnded = inningsEnded;
    }

    public BallDto getBallDto() {
        return ballDto;
    }

    public boolean isLeaderboardUpdated() {
        return leaderboardUpdated;
    }

    public boolean isInningsEnded() {
        return inningsEnded;
    }
}
