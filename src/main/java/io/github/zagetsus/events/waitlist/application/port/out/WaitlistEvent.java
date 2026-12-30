package io.github.zagetsus.events.waitlist.application.port.out;

import java.util.UUID;

public record WaitlistEvent(UUID id, int capacity, boolean open) {}
