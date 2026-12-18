# What a shift-light is
Description can be found here https://en.wikipedia.org/wiki/Shift_light

The shift light consists of a number of leds (APA-106 F5) and an 
arduino controlling the leds.

Two applications should be made, a desktop application in Java Swing compiled with Gradle to design the light patterns
and an arduino application that is programmed from the desktop application with the
configured patterns.


# LED placement
In the desktop applications it should be possible to place any number of leds
in any pattern, maybe a small canvas where one can place, move, add and remove numbered leds.

# Arduino
There is an arduino connected to the leds and the
leds are connected in number order as a led strip.
The Arduino sketch includes a few libraries needed.
Adafruit_NeoPixel.h to light the leds.
RPMReader.h to read RPM from CANbus in a car.

# The shiftlight
The application implements a shift-light.
The Arduino reads RPM reading from the CAN-bus should affect the LEDS.
There can for example light more leds as the RPM increases
or fade colors depending on the RPM. LEDs can blink with an interval that can change as the RPM changes.
LEDs can also fade in and out according to RPM.

# LED Blink pattern
LEDs changes color from a start color to an
end color depending on given RPM.
LED can have one of three blink patterns. Fixed light means the led glows steadilye means that the leds have a start interval and an end interval which they blink according to the current RPM.

All these effects works so that a start RPM value and
an end RPM value is given and the effect transform
a start color and a start blink interval to an end
color and end blink interval.

# How it worka
A user first places leds on a canvas to form a patternd. Then selects any number of leds by toggling them with the mouse on and off. A start rpm and
end rpm is selected, start color and end color, and the light pattern, solid, blink or fade with the start blink interval and the end blink interval. Unless a solid color is selected, then no interval is needed.

Now the user clicks an "Add effect" button. The selected values are added as a row in the UI. Rows can be added, removed and cloned.

For each RPM, all rows are evaluated one by one and affected leds are displayed correctly.

There is also a simulator in the UI, a slider between 0 and 9999 that the user can drag to display the effects created.

# Example
The user selects led 1, 2 and 4. Sets start RPM to 1000, abd end RPM to 2000, Start color blue, End color Red, Light pattern blink, start blink interval 1 second and end blink interval 0.1 second.
When RPM is 1000, the selected LEDS are all blue blinking at 1 second interval.
When RPM is 1500, in the middle of the selected interval, the 
leds are between blue and red and blinking with a rate in the middle of 1 second and 0.1 second.
When RPM is 2000, the end of the interval, the selected LEDS are red, blinking at 0.1 second interval.
At any other RPM between 1000 and 2000, the color and blink interval is interpolated.
When the RPM is outside 1000 and 2000, the leds are unaffected.

The User clicks "Add effect" button. The row is added among the effect rows.
Now, there should be a slider between 0 and 9999 and an image of the leds. The user can drag the RPM slider to simulate the Shift light. When the user drags, all effect rows are evaluated and the leds in the image of leds displays the value for the current rpm.

# Desktop application
The desktop computer application should be a Java Swing
application.
The application should allow the user to create a led pattern and add effects in rows below.
Each row should have the selected leds marked and the effect settings.

The image of the placement of leds that the user can toggle, input an effect row and add it to a list of rows. The list of rows should have delete and clone buttons to delete and clone effects respectively.
The effects should be able to be edited, changing start rpm, end rpm, start color, end color and blink effect values.

There should also be a simulator area with an image of the leds and an RPM slider between 0 and 9999 that the user can drag to simulate the Shift lighter.

In the application there should be a drop-down with all available serial ports. When an arduino is connected, it should be made available in the drop-down menu. Then a "Program" button should exist and that will send the effect rows to the arduino via the serial port. The protocol should be JSON.

The application should also have a file menu where one can save and load all effects created. The file on disk should be json.

The UI for effects should have a x-axis with RPM from 0 to 9999 and effects should be displayed on
that line. It should be possible to drag the rpm interval start, end and the whole interval, like
a video editor.

# Arduino
An arduino application should exist that talks via serial port with the desktop application.
The desktop application should have a program button and when pressed, all the
effects are send to the arduino and stored in its memory.
The arduino then continously read the RPM via the CAN-bus from the car and displays
all the programmed effects.
The effects are scanned one by one and displayed on the led strip continously depending
on the RPM read from the car.


# Step 2, Welcome Pattern
now this application looks awesome. Now I want the possibility to create a "Welcome pattern". It should look exactly as the current application, but the rpm slider and x axis in the effects should now be time. I want it to be possible to create an animation that is played when the arduino is powered on.
The time should be configurable from 0 to 5 seconds in 0.1 seconds interval. It should then be possible to add effects, just as it is now, but the timeline is in seconds.
When the Arduino is powered on, it should play the created animation once and then work normally as it is now.
In the desktop application it should be possible to switch between creating/editing welcome pattern and "normal" behaviour.
When programming, the welcome pattern should be stored in the arduino along with the normal effects.
The welcome pattern should also be saved/loaded from disk when saving/loading.
