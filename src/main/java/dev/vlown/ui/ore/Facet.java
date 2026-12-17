package dev.vlown.ui.ore;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Java port of the facet core of Mojang's ore-ui ({@code @react-facet/core}, MIT, (c) Microsoft Corporation): an observable value that
 * notifies listeners only when it changes, and derived facets that subscribe to their source lazily.
 * Render thread only.
 */
public final class Facet<T> {
	private final Set<Consumer<? super T>> listeners = new LinkedHashSet<>();
	/** Null for a source facet; otherwise connects a derived facet to its source and returns the disconnect. */
	private final Function<Consumer<T>, Runnable> subscription;
	private final Supplier<T> compute;
	private Runnable disconnect;
	private T value;

	private Facet(T initial, Supplier<T> compute, Function<Consumer<T>, Runnable> subscription) {
		this.value = initial;
		this.compute = compute;
		this.subscription = subscription;
	}

	public static <T> Facet<T> of(T initial) {
		return new Facet<>(initial, null, null);
	}

	public T get() {
		// An unobserved derived facet is not kept up to date, so it is computed on demand.
		return compute != null && disconnect == null ? compute.get() : value;
	}

	public void set(T next) {
		if (Objects.equals(value, next)) {
			return;
		}
		value = next;
		for (Consumer<? super T> listener : List.copyOf(listeners)) {
			listener.accept(next);
		}
	}

	/** Calls the listener with the current value and on every change. Run the result to unsubscribe. */
	public Runnable observe(Consumer<? super T> listener) {
		if (listeners.isEmpty() && subscription != null) {
			value = compute.get();
			disconnect = subscription.apply(this::set);
		}
		listeners.add(listener);
		listener.accept(value);
		return () -> {
			listeners.remove(listener);
			if (listeners.isEmpty() && disconnect != null) {
				disconnect.run();
				disconnect = null;
			}
		};
	}

	/** Derived facet, the counterpart of {@code useFacetMap}. */
	public <M> Facet<M> map(Function<? super T, M> mapper) {
		return new Facet<>(null, () -> mapper.apply(get()),
				update -> observe(next -> update.accept(mapper.apply(next))));
	}
}
