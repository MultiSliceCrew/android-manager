package androidmanager.view;

#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;

typedef FrameTimingStats = {
	var running:Bool;
	var samples:Int;
	var frames:Float;
	var missedVsyncs:Float;
	var displayRefreshRate:Float;
	var expectedMs:Float;
	var ?averageMs:Float;
	var ?measuredRefreshRate:Float;
	var ?medianMs:Float;
	var ?p95Ms:Float;
	var ?p99Ms:Float;
	var ?maxMs:Float;
	var ?jankyFrames:Int;
	var ?jankPercent:Float;
}

/**
	Watches the display's vsync with Android's Choreographer on the main thread: the real refresh rate,
	vsyncs the main thread missed (stalls that also lead to "not responding" dialogs) and percentiles of the intervals.
	Game frames are drawn on SDL's thread, so time those in Haxe.
**/
class FrameTiming {
	static inline final CLASS:String = "androidmanager/FrameTiming";

	public static var running(get, never):Bool;

	public static function start():Void {
		#if android
		JNICache.call(CLASS, "start", "()V", []);
		#end
	}

	public static function stop():Void {
		#if android
		JNICache.call(CLASS, "stop", "()V", []);
		#end
	}

	public static function reset():Void {
		#if android
		JNICache.call(CLASS, "reset", "()V", []);
		#end
	}

	public static function stats():FrameTimingStats {
		#if android
		final text:Null<String> = JNICache.call(CLASS, "getStats", "()Ljava/lang/String;", [], null);
		if (text != null) {
			try {
				return Json.parse(text);
			} catch (_:Dynamic) {}
		}
		#end
		return {
			running: false,
			samples: 0,
			frames: 0,
			missedVsyncs: 0,
			displayRefreshRate: 0,
			expectedMs: 0
		};
	}

	/**
		`System.nanoTime()` of the latest vsync the main thread saw, 0 before the first one.
	**/
	public static function latestVsyncNanos():Float {
		#if android
		return JNICache.call(CLASS, "getLatestVsyncNanos", "()D", [], 0.0);
		#else
		return 0;
		#end
	}

	/**
		Milliseconds since the latest vsync, to line game timing up with the display.
	**/
	public static function sinceVsyncMs():Float {
		#if android
		final latest:Float = latestVsyncNanos();
		if (latest <= 0) return -1;
		final now:Float = JNICache.call(CLASS, "getNowNanos", "()D", [], 0.0);
		return (now - latest) / 1e6;
		#else
		return -1;
		#end
	}

	public static function describe():String {
		final s = stats();
		if (s.samples == 0) return s.running ? "Waiting for vsyncs" : "Not running";
		return 'Display ${round(s.displayRefreshRate)} Hz, measured ${round(s.measuredRefreshRate)} Hz, median ${round(s.medianMs)} ms, p95 ${round(s.p95Ms)} ms, max ${round(s.maxMs)} ms, janky ${round(s.jankPercent)}%, missed vsyncs ${Std.int(s.missedVsyncs)}';
	}

	static function round(value:Null<Float>):Float {
		return value == null ? 0 : Math.round(value * 10) / 10;
	}

	static function get_running():Bool {
		#if android
		return JNICache.call(CLASS, "isRunning", "()Z", [], false);
		#else
		return false;
		#end
	}
}
