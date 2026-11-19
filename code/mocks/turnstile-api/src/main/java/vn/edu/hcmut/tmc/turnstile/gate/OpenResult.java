package vn.edu.hcmut.tmc.turnstile.gate;

/** Body 200 của {@code open} ({@code OpenResult} trong hợp đồng); {@code latencyMs} là độ trễ thực đo. */
public record OpenResult(boolean opened, long latencyMs) {
}
