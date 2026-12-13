// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.util.Disposer;
import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.ContainerEvent;
import java.awt.event.ContainerListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import javax.swing.JFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add interactive window title triggers and rename popup action":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/10
public final class WindowHeaderTitleMouseAdapter {
	static final String TARGET_COMPONENT_SIMPLE_NAME = "SimpleCustomDecorationPathComponent";
	private final Map<Container, ContainerListener> containerListeners = new IdentityHashMap<>();
	private final Map<Component, MouseListener> mouseListeners = new IdentityHashMap<>();
	private final BiConsumer<Component, Point> onRightClick;
	private final @Nullable JFrame targetFrame;
	/**
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#attach(Container, BiConsumer, Disposable)}
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#attachToFrame(JFrame, BiConsumer, Disposable)}
	 */
	private WindowHeaderTitleMouseAdapter(
		@Nullable JFrame targetFrame,
		@NotNull BiConsumer<Component, Point> onRightClick
	) {
		this.targetFrame = targetFrame;
		this.onRightClick = onRightClick;
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#testHeaderMouseAdapterTriggersAndTracksDynamicComponents()}
	 */
	public static @NotNull WindowHeaderTitleMouseAdapter attach(
		@NotNull Container headerContainer,
		@NotNull BiConsumer<Component, Point> onRightClick,
		@NotNull Disposable parentDisposable
	) {
		WindowHeaderTitleMouseAdapter adapter = new WindowHeaderTitleMouseAdapter(null, onRightClick);
		adapter.installSubtree(headerContainer, false);
		Disposer.register(parentDisposable, adapter::detachAll);
		return adapter;
	}
	/**
	 * - @used-by {@link WindowTitleStartupActivity#ensureAttached(Project, JFrame)}
	 * - @used-by {@link WindowTitleUiTest#testAwtFrameAdapterMatchesHeaderTitleWithoutContainerListeners()}
	 */
	public static @NotNull WindowHeaderTitleMouseAdapter attachToFrame(
		@NotNull JFrame frame,
		@NotNull BiConsumer<Component, Point> onRightClick,
		@NotNull Disposable parentDisposable
	) {
		WindowHeaderTitleMouseAdapter adapter = new WindowHeaderTitleMouseAdapter(frame, onRightClick);
		AWTEventListener awtListener = event -> {
			if (event instanceof MouseEvent mouseEvent) {
				adapter.onAwtMouseEvent(mouseEvent);
			}
		};
		Toolkit toolkit = Toolkit.getDefaultToolkit();
		toolkit.addAWTEventListener(awtListener, AWTEvent.MOUSE_EVENT_MASK);
		Disposer.register(parentDisposable, () -> toolkit.removeAWTEventListener(awtListener));
		return adapter;
	}
	/**
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#onAwtMouseEvent(MouseEvent)}
	 */
	private static boolean isInsideFrameHeaderTitle(@Nullable Component component, @NotNull JFrame frame) {
		boolean matchedHeader = false;
		boolean matchedFrame = false;
		Component cur = component;
		while (null != cur) {
			if (TARGET_COMPONENT_SIMPLE_NAME.equals(cur.getClass().getSimpleName())) {
				matchedHeader = true;
			}
			if (frame == cur) {
				matchedFrame = true;
				break;
			}
			cur = cur.getParent();
		}
		return matchedHeader && matchedFrame;
	}
	/**
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#installSubtree(Component, boolean)}
	 */
	private void attachMouseListener(@NotNull Component component) {
		if (!mouseListeners.containsKey(component)) {
			MouseListener listener = new MouseAdapter() {
				/**
				 * - @used-by {@link WindowHeaderTitleMouseAdapter#attachMouseListener(Component)}
				 * @see MouseAdapter#mousePressed(MouseEvent)
				 */
				@Override
				public void mousePressed(@NotNull MouseEvent event) {
					handlePopupTrigger(event);
				}
				/**
				 * - @used-by {@link WindowHeaderTitleMouseAdapter#attachMouseListener(Component)}
				 * @see MouseAdapter#mouseReleased(MouseEvent)
				 */
				@Override
				public void mouseReleased(@NotNull MouseEvent event) {
					handlePopupTrigger(event);
				}
			};
			component.addMouseListener(listener);
			mouseListeners.put(component, listener);
		}
	}
	/**
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#attach(Container, BiConsumer, Disposable)}
	 */
	private void detachAll() {
		for (Map.Entry<Component, MouseListener> entry : mouseListeners.entrySet()) {
			entry.getKey().removeMouseListener(entry.getValue());
		}
		mouseListeners.clear();
		for (Map.Entry<Container, ContainerListener> entry : containerListeners.entrySet()) {
			entry.getKey().removeContainerListener(entry.getValue());
		}
		containerListeners.clear();
	}
	/**
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#installContainerListener(Container, boolean)}
	 */
	private void detachSubtree(@Nullable Component component) {
		if (null != component) {
			MouseListener ml = mouseListeners.remove(component);
			if (null != ml) {
				component.removeMouseListener(ml);
			}
			if (component instanceof Container container) {
				ContainerListener cl = containerListeners.remove(container);
				if (null != cl) {
					container.removeContainerListener(cl);
				}
				for (Component child : container.getComponents()) {
					detachSubtree(child);
				}
			}
		}
	}
	/**
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#attachMouseListener(Component)}
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#onAwtMouseEvent(MouseEvent)}
	 */
	private void handlePopupTrigger(@NotNull MouseEvent event) {
		if (event.isPopupTrigger()) {
			event.consume();
			onRightClick.accept(event.getComponent(), event.getPoint());
		}
	}
	/**
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#installSubtree(Component, boolean)}
	 */
	private void installContainerListener(@NotNull Container container, boolean insideTarget) {
		if (!containerListeners.containsKey(container)) {
			ContainerListener listener = new ContainerListener() {
				/**
				 * - @used-by {@link WindowHeaderTitleMouseAdapter#installContainerListener(Container, boolean)}
				 * @see ContainerListener#componentAdded(ContainerEvent)
				 */
				@Override
				public void componentAdded(@NotNull ContainerEvent event) {
					installSubtree(event.getChild(), insideTarget);
				}
				/**
				 * - @used-by {@link WindowHeaderTitleMouseAdapter#installContainerListener(Container, boolean)}
				 * @see ContainerListener#componentRemoved(ContainerEvent)
				 */
				@Override
				public void componentRemoved(@NotNull ContainerEvent event) {
					detachSubtree(event.getChild());
				}
			};
			container.addContainerListener(listener);
			containerListeners.put(container, listener);
		}
	}
	/**
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#attach(Container, BiConsumer, Disposable)}
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#installContainerListener(Container, boolean)}
	 */
	private void installSubtree(@Nullable Component component, boolean insideTarget) {
		if (null != component) {
			boolean targetHere = insideTarget || TARGET_COMPONENT_SIMPLE_NAME.equals(component.getClass().getSimpleName());
			if (targetHere) {
				attachMouseListener(component);
			}
			if (component instanceof Container container) {
				installContainerListener(container, targetHere);
				for (Component child : container.getComponents()) {
					installSubtree(child, targetHere);
				}
			}
		}
	}
	/**
	 * - @used-by {@link WindowHeaderTitleMouseAdapter#attachToFrame(JFrame, BiConsumer, Disposable)}
	 * - @used-by {@link WindowTitleUiTest#testAwtFrameAdapterMatchesHeaderTitleWithoutContainerListeners()}
	 */
	void onAwtMouseEvent(@NotNull MouseEvent event) {
		if (null != targetFrame && event.isPopupTrigger() && isInsideFrameHeaderTitle(event.getComponent(), targetFrame)) {
			handlePopupTrigger(event);
		}
	}
}
