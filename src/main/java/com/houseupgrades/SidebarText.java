package com.houseupgrades;

import java.awt.Color;
import java.awt.Component;
import javax.swing.JLabel;
import net.runelite.client.ui.FontManager;

final class SidebarText
{
    static final float LABEL_SIZE = 13f;

    private SidebarText()
    {
    }

    static JLabel label(boolean bold, Color foreground)
    {
        JLabel label = new JLabel();
        label.setFont((bold ? FontManager.getDefaultBoldFont() : FontManager.getDefaultFont()).deriveFont(LABEL_SIZE));
        label.setForeground(foreground);
        label.setVerticalAlignment(JLabel.TOP);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    static String escapeHtml(String text)
    {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\n", "<br>");
    }

    static void setWrappedText(JLabel label, String text, int width)
    {
        label.setText("<html><div style='width: " + width + "pt'>" + escapeHtml(text) + "</div></html>");
    }
}
