package androidmanager.app;

import androidmanager.tools.Poller;
#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import lime.app.Event;

enum abstract ForegroundServiceType(String) from String to String {
	var MEDIA_PLAYBACK = "mediaPlayback";
	var DATA_SYNC = "dataSync";
	var SHORT_SERVICE = "shortService";
}

enum abstract ForegroundStopReason(String) from String to String {
	var STOPPED = "stopped";
	var USER = "user";
	var TIMEOUT = "timeout";
	var TASK = "task";
	var SYSTEM = "system";
	var ERROR = "error";
}

typedef ForegroundServiceOptions = {
	@:optional var title:String;
	@:optional var text:String;
	@:optional var subText:String;
	@:optional var icon:String;
	@:optional var color:Int;
	@:optional var serviceType:ForegroundServiceType;
	@:optional var channelId:String;
	@:optional var channelName:String;
	@:optional var progress:Int;
	@:optional var max:Int;
	@:optional var indeterminate:Bool;
	@:optional var button:String;
	@:optional var stopButton:String;
	@:optional var wakeLock:Bool;
	@:optional var stopWithTask:Bool;
}

class ForegroundService {
	private static inline final CLASS:String = "androidmanager/ForegroundService";

	public static var onStart(default, null):Event<Void->Void> = new Event<Void->Void>();
	public static var onStop(default, null):Event<(ForegroundStopReason, Float) -> Void> = new Event<(ForegroundStopReason, Float) -> Void>();
	public static var onButton(default, null):Event<Void->Void> = new Event<Void->Void>();
	public static var onError(default, null):Event<String->Void> = new Event<String->Void>();

	public static var supported(get, never):Bool;
	public static var running(get, never):Bool;
	public static var uptime(get, never):Float;
	public static var lastError(default, null):String = "";

	private static var polling:Bool = false;

	public static function start(?options:ForegroundServiceOptions):Bool {
		if (options == null)
			options = {};

		final started:Bool = invoke("start", "(Ljava/lang/String;)Z", [Json.stringify(options)], false);
		watch();
		return started;
	}

	public static function update(options:ForegroundServiceOptions):Bool
		return invoke("update", "(Ljava/lang/String;)Z", [Json.stringify(options)], false);

	public static function setText(title:String, ?text:String):Bool
		return update(text != null ? {title: title, text: text} : {title: title});

	public static function setProgress(progress:Int, max:Int = 100):Bool
		return update({progress: progress, max: max, indeterminate: false});

	public static function setIndeterminate(value:Bool = true):Bool
		return update({indeterminate: value, max: value ? 0 : 100});

	public static function stop():Void {
		invoke("stop", "()V", []);
		watch();
	}

	public static function poll():Void {
		final content:Null<String> = invoke("pollEvents", "()Ljava/lang/String;", [], "");
		if (content == null || content.length == 0)
			return;

		var events:Array<Dynamic> = [];
		try {
			events = Json.parse(content);
		} catch (e:Dynamic) {
			return;
		}

		for (event in events) {
			switch (Std.string(event.type)) {
				case "started":
					onStart.dispatch();
				case "stopped":
					final uptime:Float = event.uptime != null ? event.uptime : 0;
					onStop.dispatch(event.reason != null ? event.reason : STOPPED, uptime);
				case "button":
					onButton.dispatch();
				case "error":
					lastError = event.error != null ? event.error : "";
					onError.dispatch(lastError);
			}
		}
	}

	private static function watch():Void {
		if (polling)
			return;

		polling = true;
		var idle:Int = 0;
		var tick:Int = 0;
		Poller.add(function():Bool {
			if (++tick % 8 != 0)
				return false;
			poll();
			if (running) {
				idle = 0;
				return false;
			}
			if (++idle < 8)
				return false;
			poll();
			polling = false;
			return true;
		});
	}

	private static function get_supported():Bool
		return invoke("isSupported", "()Z", [], false);

	private static function get_running():Bool
		return invoke("isRunning", "()Z", [], false);

	private static function get_uptime():Float
		return invoke("getUptime", "()D", [], 0.0);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
