package com.ironmancoach;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicButtonUI;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;

/** The parts the pages are built from, so they all look the same. */
final class Look
{
	static final Color ORANGE = ColorScheme.BRAND_ORANGE;
	static final Color GOOD = ColorScheme.PROGRESS_COMPLETE_COLOR;
	static final Color BAD = new Color(255, 111, 100);
	static final Color SOFT = ColorScheme.LIGHT_GRAY_COLOR;
	static final Color PLAIN = new Color(198, 198, 198);
	/** Behind the name of what the page is about. */
	static final Color WARM = new Color(53, 43, 26);
	private static final Color TRACK = new Color(61, 61, 61);
	private static final Color LINE = new Color(85, 85, 85);
	private static final Color FACE = new Color(48, 48, 48);
	private static final Color LIGHT_EDGE = new Color(74, 74, 74);
	private static final Color DARK_EDGE = new Color(20, 20, 20);

	static final Icon DOWN = new Pixels(SOFT, "#########", " ####### ", "  #####  ", "   ###   ", "    #    ");
	static final Icon UP = new Pixels(SOFT, "    #    ", "   ###   ", "  #####  ", " ####### ", "#########");
	static final Icon BACK = new Pixels(SOFT, "    #", "   ##", "  ###", " ####", "#####", " ####", "  ###", "   ##", "    #");
	static final Icon CHECK = new Pixels(GOOD, "        ##", "        ##", "       ## ", "      ##  ", "##   ##   ", " #####    ", "  ###     ", "   #      ");
	static final Icon DOT = new Pixels(ORANGE, "        ", "        ", "        ", "   ##   ", "   ##   ");
	static final Icon CROSS = new Pixels(BAD, "##    ##", " ##  ## ", "  ####  ", "   ##   ", "   ##   ", "  ####  ", " ##  ## ", "##    ##");
	static final Icon FLAG = new Pixels(ORANGE, "..#######", "..###### ", "..#####  ", "..###### ", "..#######", "..", "..", "..", "..", "..", "..");
	static final Icon GLASS = new Pixels(SOFT, "   ###      ", " ##   ##    ", " #     #    ", "#       #   ", "#       #   ", "#       #   ", " #     #    ", " ##   ###   ", "   ### ##   ",
		"         ## ", "          ##", "          ##");
	/** On something that the player chose himself. */
	static final Icon PIN = new Pixels(ORANGE, " ### ", " ### ", " ### ", "#####", "  #  ", "  #  ", "  #  ");
	static final Icon STAR = new Pixels(ORANGE, "     #     ", "     #     ", "    ###    ", "    ###    ", "###########", " ######### ", "  #######  ", "   #####   ", "  #######  ", "  ###  ##  ", " ##     ## ");
	static final Icon NO_STAR = new Pixels(SOFT, "     #     ", "     #     ", "    # #    ", "    # #    ", "##### #####", " #       # ", "  #     #  ", "   #   #   ", "  #  #  #  ", "  # # # #  ", " ##     ## ");
	/** For how much better something is. */
	static final Color GAIN = new Color(47, 158, 58);
	private static final Color CELL = new Color(43, 43, 43);
	private static final Color HOVER = new Color(56, 56, 56);
	/** Size of the number of a step. */
	static final int SQUARE = 20;

	private Look()
	{
	}

	/** A small drawing: # is in its own colour, and a dot is grey. */
	private static class Pixels implements Icon
	{
		private final Color color;
		private final String[] rows;

		Pixels(Color color, String... rows)
		{
			this.color = color;
			this.rows = rows;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			for (int row = 0; row < rows.length; row++)
			{
				for (int i = 0; i < rows[row].length(); i++)
				{
					if (rows[row].charAt(i) != ' ')
					{
						g.setColor(rows[row].charAt(i) == '.' ? SOFT : color);
						g.fillRect(x + i, y + row, 1, 1);
					}
				}
			}
		}

		@Override
		public int getIconWidth()
		{
			return rows[0].length();
		}

		@Override
		public int getIconHeight()
		{
			return rows.length;
		}
	}

	static Icon dot(Color color)
	{
		return new Pixels(color, "    ", "    ", "    ", "    ", "####", "####", "####", "####");
	}

	/** A place for an item, like in the game, with an orange edge when it is the one that is open and a dot when there is more to know. */
	static JLabel slot(boolean open, boolean more, boolean pinned)
	{
		final JLabel slot = new JLabel()
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				super.paintComponent(g);
				if (more)
				{
					g.setColor(ORANGE);
					g.fillRect(getWidth() - 7, 3, 4, 4);
				}
				if (pinned)
				{
					PIN.paintIcon(this, g, 3, 3);
				}
			}
		};
		slot.setHorizontalAlignment(SwingConstants.CENTER);
		slot.setPreferredSize(new Dimension(40, 36));
		slot.setOpaque(true);
		slot.setBackground(CELL);
		slot.setBorder(open ? BorderFactory.createLineBorder(ORANGE, 2)
			: BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 1, 0, 0, DARK_EDGE), BorderFactory.createMatteBorder(0, 0, 1, 1, TRACK)));
		return slot;
	}

	/** Ten tasks in a row, of which this many are done, with what the last one gives. */
	static JComponent row(int done, String last)
	{
		final JComponent row = new JComponent()
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				final int end = 30;
				final int width = (getWidth() - end) / 9;
				for (int i = 0; i < 9; i++)
				{
					g.setColor(i < done ? ORANGE : TRACK);
					g.fillRect(i * width, 0, width - 2, getHeight());
				}
				g.setColor(ORANGE);
				g.drawRect(getWidth() - end, 0, end - 1, getHeight() - 1);
				g.setFont(FontManager.getRunescapeSmallFont());
				g.drawString(last, getWidth() - end + (end - g.getFontMetrics().stringWidth(last)) / 2, getHeight() - 3);
			}
		};
		row.setPreferredSize(new Dimension(10, 15));
		return row;
	}

	/** Things below each other. */
	static JPanel column(int gap)
	{
		final JPanel column = new JPanel(new DynamicGridLayout(0, 1, 0, gap));
		column.setOpaque(false);
		return column;
	}

	/** The same on a dark ground, for a card. */
	static JPanel card()
	{
		final JPanel card = column(0);
		card.setOpaque(true);
		card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		return card;
	}

	/** One thing on the left and one on the right, either of which can be null. */
	static JPanel sides(JComponent left, JComponent right)
	{
		final JPanel line = new JPanel(new BorderLayout(6, 0));
		line.setOpaque(false);
		if (left != null)
		{
			line.add(left, BorderLayout.CENTER);
		}
		if (right != null)
		{
			line.add(right, BorderLayout.EAST);
		}
		return line;
	}

	static JLabel label(String text, Font font, Color color)
	{
		final JLabel label = new JLabel(text);
		label.setFont(font);
		label.setForeground(color);
		return label;
	}

	static JLabel small(String text, Color color)
	{
		return label(text, FontManager.getRunescapeSmallFont(), color);
	}

	/** The name of a part of the page, with something short on the right or an empty text. */
	static JPanel section(String name, String right)
	{
		final JPanel line = sides(label(name, FontManager.getRunescapeBoldFont(), Color.WHITE), small(right, SOFT));
		line.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
		return line;
	}

	static JComponent bar(double part, Color color, int height)
	{
		final JComponent bar = new JComponent()
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				g.setColor(TRACK);
				g.fillRect(0, 0, getWidth(), getHeight());
				g.setColor(color);
				g.fillRect(0, 0, (int) Math.round(getWidth() * Math.max(0, Math.min(1, part))), getHeight());
			}
		};
		bar.setPreferredSize(new Dimension(10, height));
		return bar;
	}

	/** The number of a step, with a line down to the next one. */
	static JComponent number(int number, boolean now)
	{
		final JComponent box = new JComponent()
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				g.setColor(LINE);
				g.fillRect(SQUARE / 2 - 1, SQUARE, 2, getHeight() - SQUARE);
				g.setColor(now ? ORANGE : LINE);
				g.fillRect(0, 0, SQUARE, SQUARE);
				if (!now)
				{
					g.setColor(ColorScheme.DARK_GRAY_COLOR);
					g.fillRect(2, 2, SQUARE - 4, SQUARE - 4);
				}
				g.setFont(FontManager.getRunescapeBoldFont());
				g.setColor(now ? ColorScheme.DARKER_GRAY_COLOR : SOFT);
				final String text = Integer.toString(number);
				g.drawString(text, (SQUARE - g.getFontMetrics().stringWidth(text)) / 2 + 1, 16);
			}
		};
		box.setPreferredSize(new Dimension(SQUARE, SQUARE));
		return box;
	}

	/** Button with the edges of the game. */
	static JButton button(String name, String tooltip, Runnable action)
	{
		final JButton button = plain(name, action);
		button.setToolTipText(tooltip);
		button.setContentAreaFilled(true);
		button.setOpaque(true);
		button.setBackground(FACE);
		button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 1, 0, 0, LIGHT_EDGE),
			BorderFactory.createMatteBorder(0, 0, 1, 1, DARK_EDGE)), BorderFactory.createEmptyBorder(5, 1, 5, 1)));
		return button;
	}

	/** Text to click on, with an orange line below it when it is the one that is open. */
	static JButton tab(String name, Font font, boolean open, int line, Runnable action)
	{
		final JButton tab = plain(name, action);
		tab.setFont(font);
		mark(tab, open, line);
		return tab;
	}

	static void mark(JButton tab, boolean open, int line)
	{
		tab.setForeground(open ? Color.WHITE : SOFT);
		tab.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, line, 0, open ? ORANGE : ColorScheme.DARK_GRAY_COLOR),
			BorderFactory.createEmptyBorder(4, 0, 4, 0)));
	}

	/** Text to click on. */
	static JButton link(String name, String tooltip, Runnable action)
	{
		final JButton link = plain(name, action);
		link.setToolTipText(tooltip);
		link.setForeground(PLAIN);
		link.setHorizontalAlignment(SwingConstants.LEFT);
		link.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
		return link;
	}

	private static JButton plain(String name, Runnable action)
	{
		final JButton button = new JButton(name);
		button.setUI(new BasicButtonUI());
		button.setFont(FontManager.getRunescapeSmallFont());
		button.setForeground(Color.WHITE);
		button.setMargin(new Insets(0, 0, 0, 0));
		button.setIconTextGap(4);
		button.setContentAreaFilled(false);
		button.setOpaque(false);
		button.setFocusable(false);
		button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		button.addActionListener(e -> action.run());
		return button;
	}

	/** Lets the player click anywhere on something that is not a button. It gets lighter under the mouse, to show that. */
	static void click(JComponent on, Runnable action)
	{
		on.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		final boolean opaque = on.isOpaque();
		final Color ground = on.getBackground();
		on.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent e)
			{
				on.setOpaque(true);
				on.setBackground(HOVER);
				on.repaint();
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				on.setOpaque(opaque);
				on.setBackground(ground);
				on.repaint();
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e) && on.contains(e.getPoint()))
				{
					action.run();
				}
			}
		});
	}

	/** An open place, with a plus in it. */
	static JComponent free()
	{
		final JComponent free = new JComponent()
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				final Graphics2D pen = (Graphics2D) g.create();
				pen.setColor(LINE);
				pen.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[]{4, 3}, 0));
				pen.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
				pen.dispose();
				g.setColor(SOFT);
				g.fillRect(getWidth() / 2 - 4, getHeight() / 2 - 1, 9, 1);
				g.fillRect(getWidth() / 2, getHeight() / 2 - 5, 1, 9);
			}
		};
		free.setPreferredSize(new Dimension(SQUARE, 54));
		return free;
	}
}
