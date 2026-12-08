package androidmanager.os;

import lime.app.Event;

/**
	Suggests a quality level from 0 (lowest) to `maxLevel` from how hot the device is, the thermal headroom,
	battery saver and the game's own frame times. Feed frames with `frame(elapsed)` and listen to `onChange`.

	It steps down fast when the game struggles and only steps up after a calm while, so quality does not flicker.
**/
class AdaptiveQuality {
	public static var maxLevel:Int = 3;
	public static var level(default, null):Int = 3;
	public static var enabled:Bool = true;
	public static var targetFps:Float = 60;
	public static var downAfterSeconds:Float = 2;
	public static var upAfterSeconds:Float = 12;
	public static var slowFrameRatio:Float = 1.25;
	public static var checkInterval:Float = 1;
	public static var lastReason(default, null):String = "";

	public static var onChange(default, null):Event<Int->String->Void> = new Event<Int->String->Void>();

	static var slowTime:Float = 0;
	static var calmTime:Float = 0;
	static var sinceCheck:Float = 0;
	static var frameSum:Float = 0;
	static var frameCount:Int = 0;
	static var thermalCap:Int = -1;

	public static function reset(?startLevel:Int):Void {
		level = startLevel != null ? clamp(startLevel) : maxLevel;
		slowTime = calmTime = sinceCheck = frameSum = 0;
		frameCount = 0;
		thermalCap = -1;
		lastReason = "reset";
	}

	public static function frame(elapsed:Float):Void {
		if (!enabled || elapsed <= 0 || elapsed > 1) return;
		frameSum += elapsed;
		frameCount++;
		sinceCheck += elapsed;
		final budget:Float = 1 / Math.max(1, targetFps);
		if (elapsed > budget * slowFrameRatio) {
			slowTime += elapsed;
			calmTime = Math.max(0, calmTime - elapsed);
		} else {
			calmTime += elapsed;
			slowTime = Math.max(0, slowTime - elapsed * 0.5);
		}
		if (sinceCheck >= checkInterval) {
			sinceCheck = 0;
			thermalCap = readThermalCap();
			frameSum = 0;
			frameCount = 0;
		}
		decide();
	}

	public static function cap():Int {
		return thermalCap < 0 ? maxLevel : thermalCap;
	}

	static function decide():Void {
		final limit:Int = cap();
		if (level > limit) {
			set(limit, thermalReason());
			return;
		}
		if (slowTime >= downAfterSeconds && level > 0) {
			slowTime = 0;
			calmTime = 0;
			set(level - 1, "slow frames");
			return;
		}
		if (calmTime >= upAfterSeconds && level < limit) {
			calmTime = 0;
			set(level + 1, "steady frames");
		}
	}

	static function set(value:Int, reason:String):Void {
		value = clamp(value);
		if (value == level) return;
		level = value;
		lastReason = reason;
		onChange.dispatch(level, reason);
	}

	static function readThermalCap():Int {
		#if android
		var result:Int = maxLevel;
		try {
			final status:Int = androidmanager.battery.Battery.thermalStatus;
			if (status >= 4) result = 0;
			else if (status == 3) result = Std.int(Math.min(result, 1));
			else if (status == 2) result = Std.int(Math.min(result, maxLevel - 1));
			final headroom:Float = androidmanager.battery.Battery.getThermalHeadroom(10);
			if (headroom >= 1) result = Std.int(Math.min(result, 1));
			else if (headroom >= 0.85) result = Std.int(Math.min(result, maxLevel - 1));
			if (androidmanager.battery.Battery.powerSave) result = Std.int(Math.min(result, maxLevel - 1));
		} catch (_:Dynamic) {}
		return result;
		#else
		return -1;
		#end
	}

	static function thermalReason():String {
		#if android
		try {
			if (androidmanager.battery.Battery.powerSave) return "battery saver";
		} catch (_:Dynamic) {}
		#end
		return "device is hot";
	}

	static inline function clamp(value:Int):Int {
		return value < 0 ? 0 : (value > maxLevel ? maxLevel : value);
	}
}
