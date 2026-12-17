package dev.vlown;

/** Lets the render state of a living entity carry the snow tint from extraction to submission. */
public interface SnowCarrier {
	int vlown$getSnow();

	void vlown$setSnow(int tint);
}
