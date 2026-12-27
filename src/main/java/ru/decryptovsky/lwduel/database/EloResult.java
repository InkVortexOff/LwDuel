package ru.decryptovsky.lwduel.database;

public record EloResult(int winnerOld, int winnerNew, int loserOld, int loserNew) {

    public int winnerDelta() {
        return winnerNew - winnerOld;
    }

    public int loserDelta() {
        return loserNew - loserOld;
    }
}
