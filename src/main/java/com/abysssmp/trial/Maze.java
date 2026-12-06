package com.abysssmp.trial;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A labyrinth built high in the sky above an altar. Every block it changes is
 * saved and put back by {@link #restore()}.
 */
public final class Maze {

    private static final int SCALE = 2;      // each maze cell is 2x2 blocks
    private static final int WALL_HEIGHT = 3;

    private final Map<Block, BlockData> saved = new LinkedHashMap<>();
    private final World world;
    private final int x0, z0, baseY, width;
    private Location start;

    private Maze(World world, int x0, int z0, int baseY, int width) {
        this.world = world;
        this.x0 = x0;
        this.z0 = z0;
        this.baseY = baseY;
        this.width = width;
    }

    public static Maze build(Location around, int cells, Random rnd) {
        int g = cells * 2 + 1;
        int width = g * SCALE;
        World w = around.getWorld();
        int baseY = Math.min(w.getMaxHeight() - WALL_HEIGHT - 4, around.getBlockY() + 80);
        Maze maze = new Maze(w, around.getBlockX() - width / 2, around.getBlockZ() - width / 2, baseY, width);

        boolean[][] wall = new boolean[g][g];
        for (boolean[] row : wall) java.util.Arrays.fill(row, true);
        // iterative depth-first carve
        Deque<int[]> stack = new ArrayDeque<>();
        wall[1][1] = false;
        stack.push(new int[]{1, 1});
        int[][] dirs = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}};
        while (!stack.isEmpty()) {
            int[] cur = stack.peek();
            List<int[]> options = new ArrayList<>();
            for (int[] d : dirs) {
                int nx = cur[0] + d[0], nz = cur[1] + d[1];
                if (nx > 0 && nz > 0 && nx < g - 1 && nz < g - 1 && wall[nx][nz]) options.add(d);
            }
            if (options.isEmpty()) { stack.pop(); continue; }
            Collections.shuffle(options, rnd);
            int[] d = options.get(0);
            wall[cur[0] + d[0] / 2][cur[1] + d[1] / 2] = false;
            wall[cur[0] + d[0]][cur[1] + d[1]] = false;
            stack.push(new int[]{cur[0] + d[0], cur[1] + d[1]});
        }

        int goalX = g - 2, goalZ = g - 2;
        for (int gx = 0; gx < g; gx++) {
            for (int gz = 0; gz < g; gz++) {
                for (int bx = 0; bx < SCALE; bx++) {
                    for (int bz = 0; bz < SCALE; bz++) {
                        int x = maze.x0 + gx * SCALE + bx;
                        int z = maze.z0 + gz * SCALE + bz;
                        boolean goal = gx == goalX && gz == goalZ;
                        maze.set(x, baseY, z, goal ? Material.GOLD_BLOCK : Material.DEEPSLATE_TILES);
                        for (int y = 1; y <= WALL_HEIGHT; y++) {
                            maze.set(x, baseY + y, z, wall[gx][gz] ? Material.POLISHED_BLACKSTONE_BRICKS : Material.AIR);
                        }
                        maze.set(x, baseY + WALL_HEIGHT + 1, z, Material.BARRIER);
                    }
                }
            }
        }
        maze.start = new Location(w, maze.x0 + SCALE + 1, baseY + 1, maze.z0 + SCALE + 1);
        return maze;
    }

    private void set(int x, int y, int z, Material m) {
        Block b = world.getBlockAt(x, y, z);
        if (!saved.containsKey(b)) saved.put(b, b.getBlockData());
        b.setType(m, false);
    }

    public Location start() {
        return start.clone();
    }

    public boolean contains(Block b) {
        return saved.containsKey(b);
    }

    public boolean inside(Location l) {
        return l.getWorld() == world
                && l.getX() >= x0 && l.getX() < x0 + width
                && l.getZ() >= z0 && l.getZ() < z0 + width
                && l.getY() >= baseY - 1 && l.getY() <= baseY + WALL_HEIGHT + 2;
    }

    public boolean onGoal(Location l) {
        return inside(l) && l.clone().subtract(0, 0.2, 0).getBlock().getType() == Material.GOLD_BLOCK;
    }

    public void restore() {
        for (Map.Entry<Block, BlockData> e : saved.entrySet()) e.getKey().setBlockData(e.getValue(), false);
        saved.clear();
    }
}
