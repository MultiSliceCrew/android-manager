package androidmanager.view;

#if android
import androidmanager.jni.JNICache;
#end

/**
 * Keeps the back gesture from firing when a swipe starts at the left or right edge, on Android 10 and later.
 * Android allows at most 200dp of each edge to be excluded, so the band is centered on `centerY`
 * (0 is the top of the screen, 1 the bottom), which should be where the player's fingers are.
 */
class SystemGestures
{
	private static inline final CLASS:String = "androidmanager/GestureExclusion";

	public static var supported(get, never):Bool;

	public static var active(get, never):Bool;

	/**
	 * Excludes the left and right edges around `centerY` from the back gesture.
	 */
	public static function excludeEdges(left:Bool = true, right:Bool = true, centerY:Float = 0.75):Void
		invoke("setEdges", "(ZZF)V", [left, right, centerY]);

	public static function clear():Void
		invoke("clear", "()V", []);

	/**
	 * The width of the system gesture areas in pixels: left, top, right and bottom.
	 */
	public static function edgeInsets():Array<Int>
	{
		final value:String = invoke("getEdgeInsets", "()Ljava/lang/String;", [], "0,0,0,0");
		return [for (part in value.split(",")) Std.parseInt(part) ?? 0];
	}

	private static function get_supported():Bool
		return invoke("isSupported", "()Z", [], false);

	private static function get_active():Bool
		return invoke("isActive", "()Z", [], false);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic
	{
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
