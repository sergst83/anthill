package ru.sergst.anthill;

import ru.sergst.anthill.entities.World;

import javax.swing.*;
import java.awt.*;

import static java.awt.BorderLayout.CENTER;
import static javax.swing.WindowConstants.EXIT_ON_CLOSE;

public class Main {
    public static void main(String[] args) {
        World world = new World();
        JFrame frame = new JFrame("Ant hill");
        frame.setDefaultCloseOperation(EXIT_ON_CLOSE);
        frame.setResizable(false);
        frame.setLayout(new BorderLayout());
        frame.add(world, CENTER);

        JButton pauseButton = new JButton("Pause");
        pauseButton.addActionListener(e -> {
            if (world.getTimer().isRunning()) {
                world.getTimer().stop();
                pauseButton.setText("Resume");
            } else {
                world.getTimer().start();
                pauseButton.setText("Pause");
            }
        });
        JPanel controlPanel = new JPanel();
        controlPanel.add(pauseButton);
        frame.add(controlPanel, BorderLayout.SOUTH);

        frame.setLocationRelativeTo(null);
        frame.pack();
        frame.setVisible(true);
    }
}
