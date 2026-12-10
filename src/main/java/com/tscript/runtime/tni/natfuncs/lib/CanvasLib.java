package com.tscript.runtime.tni.natfuncs.lib;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.typing.*;
import com.tscript.runtime.view.EventObjects;
import com.tscript.runtime.view.GraphicsContext;
import com.tscript.runtime.view.Surface;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.tscript.runtime.tni.natfuncs.lib.LibFunction.*;

/**
 * The builtin namespace {@code canvas} of the reference implementation: drawing onto the
 * canvas or onto {@code canvas.Bitmap} objects, and the event classes of the canvas.
 */
public final class CanvasLib {

    private CanvasLib() {
    }

    private static GraphicsContext graphics(Environment env) {
        return GraphicsContext.of(env.getCurrentThread().getVM());
    }

    private static Surface target(Environment env) {
        return graphics(env).target();
    }

    /** A function of the canvas whose arguments must all be numbers. */
    private interface NumericBody {
        void draw(Surface target, double[] args);
    }

    private static Member numeric(String name, String[] params, NumericBody body) {
        String qualified = "canvas." + name;
        return member(qualified, (env, args) -> {
            if (!requireNumbers(env, qualified, args, params)) return null;
            double[] values = new double[params.length];
            for (int i = 0; i < params.length; i++) values[i] = number(args.get(i));
            body.draw(target(env), values);
            return Null.INSTANCE;
        });
    }

    public static final Type BITMAP = Type.newBuilder("canvas.Bitmap")
            .setConstructor(CanvasLib::newBitmap)
            .build();

    public static Type create() {
        TypeBuilder b = Type.newBuilder("canvas").setAbstract(true);
        b.addMember(member("canvas.width", (env, args) -> new TInteger(target(env).width())));
        b.addMember(member("canvas.height", (env, args) -> new TInteger(target(env).height())));
        b.addMember(member("canvas.setLineWidth", (env, args) -> {
            if (!requireNumbers(env, "canvas.setLineWidth", args, "width")) return null;
            double width = number(args.get(0));
            if (!(width > 0)) {
                env.reportRuntimeError("argument 'width' of canvas.setLineWidth must be positive");
                return null;
            }
            target(env).setLineWidth(width);
            return Null.INSTANCE;
        }));
        b.addMember(numeric("setLineColor", new String[]{"red", "green", "blue", "alpha"},
                (t, a) -> t.setLineColor(a[0], a[1], a[2], a[3])));
        b.addMember(numeric("setFillColor", new String[]{"red", "green", "blue", "alpha"},
                (t, a) -> t.setFillColor(a[0], a[1], a[2], a[3])));
        b.addMember(numeric("setOpacity", new String[]{"alpha"}, (t, a) -> t.setOpacity(a[0])));
        b.addMember(member("canvas.setFont", (env, args) -> {
            if (!(args.get(0) instanceof TString face)) {
                env.reportRuntimeError(mismatch("canvas.setFont", "fontface", "a String", args.get(0)));
                return null;
            }
            if (!isNumber(args.get(1)) || !(number(args.get(1)) > 0)) {
                env.reportRuntimeError("argument 'fontsize' of canvas.setFont must be a positive number");
                return null;
            }
            target(env).setFont(face.getValue(), number(args.get(1)));
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.setTextAlign", (env, args) -> {
            if (!(args.get(0) instanceof TString align) || !Set.of("left", "center", "right").contains(align.getValue())) {
                env.reportRuntimeError("argument 'alignment' of canvas.setTextAlign must be \"left\", \"center\" or \"right\"");
                return null;
            }
            target(env).setTextAlign(align.getValue());
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.clear", (env, args) -> {
            target(env).clear();
            return Null.INSTANCE;
        }));
        b.addMember(numeric("line", new String[]{"x1", "y1", "x2", "y2"}, (t, a) -> t.line(a[0], a[1], a[2], a[3])));
        b.addMember(numeric("rect", new String[]{"left", "top", "width", "height"}, (t, a) -> t.rect(a[0], a[1], a[2], a[3])));
        b.addMember(numeric("fillRect", new String[]{"left", "top", "width", "height"}, (t, a) -> t.fillRect(a[0], a[1], a[2], a[3])));
        b.addMember(numeric("frameRect", new String[]{"left", "top", "width", "height"}, (t, a) -> t.frameRect(a[0], a[1], a[2], a[3])));
        b.addMember(circleFunction("circle", (t, a) -> t.circle(a[0], a[1], a[2])));
        b.addMember(circleFunction("fillCircle", (t, a) -> t.fillCircle(a[0], a[1], a[2])));
        b.addMember(circleFunction("frameCircle", (t, a) -> t.frameCircle(a[0], a[1], a[2])));
        b.addMember(member("canvas.curve", (env, args) -> {
            double[][] points = points(env, "canvas.curve", args.get(0));
            if (points == null) return null;
            if (!(args.get(1) instanceof TBoolean closed)) {
                env.reportRuntimeError(mismatch("canvas.curve", "closed", "a Boolean", args.get(1)));
                return null;
            }
            target(env).curve(points, closed.getValue());
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.fillArea", (env, args) -> {
            double[][] points = points(env, "canvas.fillArea", args.get(0));
            if (points == null) return null;
            target(env).fillArea(points);
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.frameArea", (env, args) -> {
            double[][] points = points(env, "canvas.frameArea", args.get(0));
            if (points == null) return null;
            target(env).frameArea(points);
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.text", (env, args) -> {
            if (!requireNumbers(env, "canvas.text", args, "x", "y")) return null;
            String text = com.tscript.runtime.tni.TNIUtils.toString(env, args.get(2));
            if (text == null) return null;
            target(env).text(number(args.get(0)), number(args.get(1)), text);
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.reset", (env, args) -> {
            target(env).reset();
            return Null.INSTANCE;
        }));
        b.addMember(numeric("shift", new String[]{"dx", "dy"}, (t, a) -> t.shift(a[0], a[1])));
        b.addMember(numeric("scale", new String[]{"factor"}, (t, a) -> t.scale(a[0])));
        b.addMember(numeric("rotate", new String[]{"angle"}, (t, a) -> t.rotate(a[0])));
        b.addMember(member("canvas.transform", (env, args) -> {
            double[][] matrix = numbers(env, "canvas.transform", "A", args.get(0), 2, 2);
            if (matrix == null) return null;
            double[][] vector = numbers(env, "canvas.transform", "b", new TArray(List.of(args.get(1))), 1, 2);
            if (vector == null) return null;
            target(env).transform(matrix[0][0], matrix[0][1], matrix[1][0], matrix[1][1], vector[0][0], vector[0][1]);
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.setDrawingTarget", (env, args) -> {
            TObject bitmap = args.get(0);
            if (bitmap == Null.INSTANCE) graphics(env).setTarget(null);
            else if (bitmap instanceof BitmapObject bmp) graphics(env).setTarget(bmp.surface);
            else {
                env.reportRuntimeError(mismatch("canvas.setDrawingTarget", "bitmap", "a canvas.Bitmap or null", bitmap));
                return null;
            }
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.paintImage", (env, args) -> {
            if (!requireNumbers(env, "canvas.paintImage", args, "x", "y")) return null;
            Surface source = source(env, "canvas.paintImage", args.get(2));
            if (source == null) return null;
            target(env).paintImage(number(args.get(0)), number(args.get(1)), source);
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.paintImageSection", (env, args) -> {
            List<TObject> numbers = new ArrayList<>(args.subList(0, 4));
            numbers.addAll(args.subList(5, 9));
            if (!requireNumbers(env, "canvas.paintImageSection", numbers, "dx", "dy", "dw", "dh", "sx", "sy", "sw", "sh")) return null;
            Surface source = source(env, "canvas.paintImageSection", args.get(4));
            if (source == null) return null;
            double[] v = new double[8];
            for (int i = 0; i < 8; i++) v[i] = number(numbers.get(i));
            target(env).paintImageSection(v[0], v[1], v[2], v[3], source, v[4], v[5], v[6], v[7]);
            return Null.INSTANCE;
        }));
        b.addMember(member("canvas.getPixel", (env, args) -> {
            if (!requireIntegers(env, "canvas.getPixel", args, "x", "y")) return null;
            int[] rgba = target(env).getPixel(((TInteger) args.get(0)).getValue(), ((TInteger) args.get(1)).getValue());
            if (rgba == null) {
                env.reportRuntimeError("canvas.getPixel: the position is outside of the drawing area");
                return null;
            }
            List<TObject> values = new ArrayList<>();
            for (int v : rgba) values.add(new TInteger(v));
            return new TArray(values);
        }));
        b.addMember(member("canvas.setPixel", (env, args) -> {
            if (!requireIntegers(env, "canvas.setPixel", args, "x", "y")) return null;
            double[][] data = numbers(env, "canvas.setPixel", "data", new TArray(List.of(args.get(2))), 1, 4);
            if (data == null) return null;
            target(env).setPixel(((TInteger) args.get(0)).getValue(), ((TInteger) args.get(1)).getValue(),
                    (int) data[0][0], (int) data[0][1], (int) data[0][2], (int) data[0][3]);
            return Null.INSTANCE;
        }));

        b.addMember(Member.of(Visibility.PUBLIC, false, "Bitmap", BITMAP));
        b.addMember(Member.of(Visibility.PUBLIC, false, "MouseMoveEvent", EventObjects.MOUSE_MOVE_EVENT));
        b.addMember(Member.of(Visibility.PUBLIC, false, "MouseButtonEvent", EventObjects.MOUSE_BUTTON_EVENT));
        b.addMember(Member.of(Visibility.PUBLIC, false, "KeyboardEvent", EventObjects.KEYBOARD_EVENT));
        b.addMember(Member.of(Visibility.PUBLIC, false, "ResizeEvent", EventObjects.RESIZE_EVENT));
        return b.build();
    }

    /** circle, fillCircle and frameCircle: the radius must not be negative. */
    private static Member circleFunction(String name, NumericBody body) {
        String qualified = "canvas." + name;
        String[] params = {"x", "y", "radius"};
        return member(qualified, (env, args) -> {
            if (!requireNumbers(env, qualified, args, params)) return null;
            double[] values = {number(args.get(0)), number(args.get(1)), number(args.get(2))};
            if (values[2] < 0) {
                env.reportRuntimeError("argument 'radius' of " + qualified + " must not be negative");
                return null;
            }
            body.draw(target(env), values);
            return Null.INSTANCE;
        });
    }

    private static boolean requireIntegers(Environment env, String function, List<TObject> args, String... names) {
        for (int i = 0; i < names.length; i++) {
            if (!(args.get(i) instanceof TInteger)) {
                env.reportRuntimeError(mismatch(function, names[i], "an Integer", args.get(i)));
                return false;
            }
        }
        return true;
    }

    private static Surface source(Environment env, String function, TObject source) {
        if (source == Null.INSTANCE) return graphics(env).canvas();
        if (source instanceof BitmapObject bitmap) return bitmap.surface;
        env.reportRuntimeError(mismatch(function, "source", "a canvas.Bitmap or null", source));
        return null;
    }

    /** An array of points [[x, y], ...]. */
    private static double[][] points(Environment env, String function, TObject points) {
        if (!(points instanceof TArray array)) {
            env.reportRuntimeError(mismatch(function, "points", "an Array of points [x, y]", points));
            return null;
        }
        return numbers(env, function, "points", array, array.getValue().size(), 2);
    }

    /** An array of rows arrays with columns numbers each. */
    private static double[][] numbers(Environment env, String function, String parameter, TObject value, int rows, int columns) {
        String expected = rows == 1 ? "an Array of " + columns + " numbers" : "an Array of " + rows + " Arrays of " + columns + " numbers";
        if (!(value instanceof TArray array) || array.getValue().size() != rows) {
            env.reportRuntimeError(mismatch(function, parameter, expected, value));
            return null;
        }
        double[][] result = new double[rows][columns];
        for (int i = 0; i < rows; i++) {
            if (!(array.getValue().get(i) instanceof TArray row) || row.getValue().size() != columns) {
                env.reportRuntimeError("argument '" + parameter + "' of " + function + " must be " + expected);
                return null;
            }
            for (int j = 0; j < columns; j++) {
                TObject item = row.getValue().get(j);
                if (!isNumber(item)) {
                    env.reportRuntimeError("argument '" + parameter + "' of " + function + " must be " + expected);
                    return null;
                }
                result[i][j] = number(item);
            }
        }
        return result;
    }

    /* ---------------- Bitmap ---------------- */

    private static TObject newBitmap(Environment env, List<TObject> args) {
        TObject resourceOrWidth = args.get(0);
        if (resourceOrWidth instanceof TInteger width) {
            if (!(args.get(1) instanceof TInteger height)) {
                env.reportRuntimeError(mismatch("canvas.Bitmap", "height", "an Integer", args.get(1)));
                return null;
            }
            if (width.getValue() <= 0 || height.getValue() <= 0 || (long) width.getValue() * height.getValue() > 100_000_000L) {
                env.reportRuntimeError("invalid size of canvas.Bitmap: " + width.getValue() + " x " + height.getValue());
                return null;
            }
            return new BitmapObject(new Surface(width.getValue(), height.getValue()));
        }
        if (resourceOrWidth instanceof TString resource) {
            try {
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(DataUri.decode(resource.getValue())));
                if (image == null) throw new IOException("unsupported image format");
                return new BitmapObject(new Surface(image));
            }
            catch (IOException | IllegalArgumentException e) {
                env.reportRuntimeError("can not create a canvas.Bitmap from the resource: " + e.getMessage());
                return null;
            }
        }
        env.reportRuntimeError(mismatch("canvas.Bitmap", "resourceOrWidth", "a data URI (String) or a width (Integer)", resourceOrWidth));
        return null;
    }

    /** A canvas.Bitmap object: an image that can be drawn onto and painted onto the canvas. */
    public static final class BitmapObject implements TObject {

        final Surface surface;
        private final List<Member> members;

        BitmapObject(Surface surface) {
            this.surface = surface;
            this.members = List.of(
                    member("canvas.Bitmap.width", (env, args) -> new TInteger(surface.width())),
                    member("canvas.Bitmap.height", (env, args) -> new TInteger(surface.height())));
        }

        @Override
        public Type getType() {
            return BITMAP;
        }

        @Override
        public Iterable<Member> getMembers() {
            return members;
        }

        @Override
        public String toString() {
            return getDisplayName();
        }
    }

    /** Decodes data URIs: {@code data:[<media type>][;base64],<data>}. */
    static final class DataUri {

        private DataUri() {
        }

        static byte[] decode(String uri) {
            if (!uri.startsWith("data:")) throw new IllegalArgumentException("a data URI (data:...) is required");
            int comma = uri.indexOf(',');
            if (comma < 0) throw new IllegalArgumentException("invalid data URI");
            String header = uri.substring(5, comma);
            String data = uri.substring(comma + 1);
            if (header.endsWith(";base64"))
                return Base64.getMimeDecoder().decode(data);
            return URLDecoder.decode(data, StandardCharsets.UTF_8).getBytes(StandardCharsets.ISO_8859_1);
        }
    }
}
