package com.taobitk.shield.client;

public class ClientShieldData {
    public static double currentShield = 0.0;
    public static double maxShield = 0.0;

    public static void update(double current, double max) {
        currentShield = current;
        maxShield = max;
    }
}
