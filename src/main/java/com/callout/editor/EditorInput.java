package com.callout.editor;

import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import javax.swing.SwingUtilities;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.input.MouseWheelListener;

/**
 * Routes the client's keyboard and mouse into the editor while it is open, and swallows the
 * events so the game underneath never sees them.
 */
public final class EditorInput
{
	private final EditorController controller;

	private final KeyListener keys = new KeyListener()
	{
		@Override
		public void keyTyped(KeyEvent e)
		{
			if (controller.keyTyped(e.getKeyChar(), e.isControlDown() || e.isAltDown() || e.isMetaDown()))
			{
				e.consume();
			}
		}

		@Override
		public void keyPressed(KeyEvent e)
		{
			if (controller.keyPressed(e))
			{
				e.consume();
			}
		}

		@Override
		public void keyReleased(KeyEvent e)
		{
		}
	};

	private final MouseAdapter mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			if (controller.isActive())
			{
				controller.mousePressed(e.getPoint(), SwingUtilities.isRightMouseButton(e));
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			if (controller.isActive())
			{
				if (SwingUtilities.isLeftMouseButton(e))
				{
					controller.mouseReleased(e.getPoint(), e.isShiftDown());
				}
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			if (controller.isActive())
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseDragged(MouseEvent e)
		{
			if (controller.isActive())
			{
				controller.mouseDragged(e.getPoint());
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseMoved(MouseEvent e)
		{
			if (controller.isActive())
			{
				controller.mouseMoved(e.getPoint());
				e.consume();
			}
			return e;
		}
	};

	private final MouseWheelListener wheel;

	public EditorInput(EditorController controller)
	{
		this.controller = controller;
		this.wheel = e ->
		{
			if (controller.isActive())
			{
				controller.mouseWheel(e.getWheelRotation());
				e.consume();
			}
			return e;
		};
	}

	public void register(KeyManager keyManager, MouseManager mouseManager)
	{
		keyManager.registerKeyListener(keys);
		mouseManager.registerMouseListener(mouse);
		mouseManager.registerMouseWheelListener(wheel);
	}

	public void unregister(KeyManager keyManager, MouseManager mouseManager)
	{
		keyManager.unregisterKeyListener(keys);
		mouseManager.unregisterMouseListener(mouse);
		mouseManager.unregisterMouseWheelListener(wheel);
	}
}
