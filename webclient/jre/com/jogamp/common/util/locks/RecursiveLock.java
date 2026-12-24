package com.jogamp.common.util.locks;

public interface RecursiveLock {
	boolean isLocked();

	default boolean isOwner(Thread thread) {
		return isLocked();
	}
}
