package org.adham.drivdeck;

final class CarQueue {
    private CarQueue() {
    }

    /** Index the next/previous button moves to, or -1 when there is nowhere to go. */
    static int skipTarget(int current, int count, int direction, boolean loop) {
        if (count <= 1 || direction == 0 || current < 0 || current >= count) {
            return -1;
        }
        int target = current + direction;
        if (target < 0 || target >= count) {
            if (!loop) {
                return -1;
            }
            target = ((target % count) + count) % count;
        }
        return target == current ? -1 : target;
    }
}
