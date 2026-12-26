package com.krikbuzz.match;

public record BallDto(
        String type,
        int seq,
        String matchId,
        int innings,
        int over,
        int ballInOver,
        String batter,
        String nonStriker,
        String bowler,
        int runsBat,
        int extras,
        String extraType,
        WicketDto wicket,
        String commentary,
        String commentarySource,
        Score score
) {
    public record WicketDto(String type, String playerOut) {
    }

    public static BallDto from(Ball b, Score score) {
        WicketDto wicket = b.getWicketType() != null
                ? new WicketDto(b.getWicketType(), b.getPlayerOut())
                : null;
        return new BallDto(
                "ball",
                b.getSeq(),
                b.getMatchId(),
                b.getInnings(),
                b.getOverNo(),
                b.getBallInOver(),
                b.getBatter(),
                b.getNonStriker(),
                b.getBowler(),
                b.getRunsBat(),
                b.getExtras(),
                b.getExtraType(),
                wicket,
                b.getCommentary(),
                b.getCommentarySource(),
                score
        );
    }
}
