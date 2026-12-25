// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

thickness=2;
width = 105;
depth = 45;
height = 40;
lidInset = 1;
lidTolerance = 0.5;

holeHeight = 2;
holeWidth = 6;

module box() {
cube([width, depth, thickness]);

translate([-thickness, -thickness, 0]) {
    cube([width+thickness*2, thickness, height+thickness+lidInset]);
}
translate([-thickness, depth, 0]) {
    cube([width + thickness*2, thickness, height+thickness+lidInset]);
}
translate([-thickness, 0, 0]) {
    cube([thickness, depth, height+thickness+lidInset]);
}
translate([width, 0, 0]) {
    cube([thickness, depth, height+thickness+lidInset]);
}

}
translate([0, depth + 10, 0]) {
    cube([width + thickness*2, depth + thickness * 2, thickness]);
    translate([thickness + lidTolerance, thickness + lidTolerance, thickness]) {
        cube([width-lidTolerance*2, depth - lidTolerance*2, lidInset]);
    }
}

difference() {
    box();
    translate([-thickness, 18.5-7.5+3.5, thickness + 11.5-10/2]) {
        cube([thickness, 15, 10]);
    }
    translate([width/2, -thickness, height+thickness-holeHeight]) {
        cube([holeWidth, thickness, holeHeight+lidInset]);
    }
    translate([width/2, depth, height+thickness-holeHeight]) {
        cube([holeWidth, thickness, holeHeight+lidInset]);
    }
}