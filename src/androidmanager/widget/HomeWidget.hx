package androidmanager.widget;

import androidmanager.tools.Poller;
#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import lime.app.Event;

typedef HomeWidgetState = {
	@:optional var title:String;
	@:optional var text:String;
	@:optional var image:String;
	@:optional var background:Int;
	@:optional var textColor:Int;
	@:optional var button:String;
	@:optional var action:String;
	@:optional var buttonAction:String;
	@:optional var progress:Int;
	@:optional var max:Int;
	@:optional var indeterminate:Bool;
}

class HomeWidget {
	private static inline final CLASS:String = "androidmanager/HomeWidget";

	public static var onClick(default, null):Event<String->Void> = new Event<String->Void>();
	public static var onAdded(default, null):Event<Void->Void> = new Event<Void->Void>();
	public static var onRemoved(default, null):Event<Void->Void> = new Event<Void->Void>();

	public static var count(get, never):Int;
	public static var canPin(get, never):Bool;
	public static var listening(default, null):Bool = false;

	public static function listen():Void {
		invoke("listen", "()V", []);
		poll();

		if (listening)
			return;

		listening = true;
		var tick:Int = 0;
		Poller.add(function():Bool {
			if (!listening)
				return true;
			if (++tick % 15 == 0)
				poll();
			return false;
		});
	}

	public static function stopListening():Void
		listening = false;

	public static function set(state:HomeWidgetState):Bool
		return invoke("set", "(Ljava/lang/String;Z)Z", [Json.stringify(state), false], false);

	public static function replace(state:HomeWidgetState):Bool
		return invoke("set", "(Ljava/lang/String;Z)Z", [Json.stringify(state), true], false);

	public static function setText(title:String, ?text:String):Bool
		return set(text != null ? {title: title, text: text} : {title: title});

	public static function setProgress(progress:Int, max:Int = 100):Bool
		return set({progress: progress, max: max, indeterminate: false});

	public static function hideProgress():Bool
		return set({max: 0, indeterminate: false});

	public static function setButton(label:Null<String>, action:String = "button"):Bool
		return set({button: label != null ? label : "", buttonAction: action});

	public static function clear():Bool
		return replace({});

	public static function state():HomeWidgetState {
		final raw:Null<String> = invoke("getState", "()Ljava/lang/String;", [], "{}");
		try {
			return Json.parse(raw != null && raw.length > 0 ? raw : "{}");
		} catch (e:Dynamic) {
			return {};
		}
	}

	public static function refresh():Bool
		return invoke("refresh", "()Z", [], false);

	public static function requestPin():Bool
		return invoke("requestPin", "()Z", [], false);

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
				case "click":
					onClick.dispatch(event.action != null ? event.action : "");
				case "added":
					onAdded.dispatch();
				case "removed":
					onRemoved.dispatch();
			}
		}
	}

	private static function get_count():Int
		return invoke("getCount", "()I", [], 0);

	private static function get_canPin():Bool
		return invoke("canPin", "()Z", [], false);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
