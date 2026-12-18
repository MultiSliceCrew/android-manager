package androidmanager.app;

import androidmanager.tools.Poller;
#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import lime.app.Event;

typedef ReferrerDetails = {
	var ok:Bool;
	var error:String;
	var code:Int;
	@:optional var referrer:String;
	@:optional var clickTime:Float;
	@:optional var installTime:Float;
	@:optional var clickServerTime:Float;
	@:optional var installServerTime:Float;
	@:optional var instantExperience:Bool;
	@:optional var installVersion:String;
	@:optional var params:Map<String, String>;
	@:optional var source:String;
	@:optional var medium:String;
	@:optional var campaign:String;
	@:optional var content:String;
	@:optional var term:String;
}

class InstallReferrer {
	private static inline final CLASS:String = "androidmanager/InstallReferrer";

	public static var onResult(default, null):Event<ReferrerDetails->Void> = new Event<ReferrerDetails->Void>();

	public static var available(get, never):Bool;
	public static var busy(get, never):Bool;
	public static var details(default, null):Null<ReferrerDetails> = null;

	private static var callbacks:Array<ReferrerDetails->Void> = [];
	private static var polling:Bool = false;

	public static function get(?callback:ReferrerDetails->Void, useCache:Bool = true):Bool {
		if (!invoke("fetch", "(Z)Z", [useCache], false))
			return false;

		if (callback != null)
			callbacks.push(callback);

		if (polling)
			return true;

		polling = true;
		var ticks:Int = 0;
		Poller.add(function():Bool {
			final raw:Null<String> = invoke("pollResult", "()Ljava/lang/String;", [], "");
			if (raw == null || raw.length == 0) {
				if (++ticks < 1875)
					return false;
				deliver({ok: false, error: "timeout", code: -1});
				return true;
			}

			var result:ReferrerDetails = {ok: false, error: "invalid", code: -1};
			try {
				result = Json.parse(raw);
			} catch (e:Dynamic) {}
			deliver(result);
			return true;
		});
		return true;
	}

	public static function cached():Null<ReferrerDetails> {
		final raw:Null<String> = invoke("getCached", "()Ljava/lang/String;", [], "");
		if (raw == null || raw.length == 0)
			return null;

		try {
			return expand(Json.parse(raw));
		} catch (e:Dynamic) {
			return null;
		}
	}

	public static function clearCache():Void
		invoke("clearCache", "()V", []);

	public static function parse(referrer:String):Map<String, String> {
		final params:Map<String, String> = [];
		if (referrer == null || referrer.length == 0)
			return params;

		for (pair in referrer.split("&")) {
			if (pair.length == 0)
				continue;

			final index:Int = pair.indexOf("=");
			final key:String = decode(index == -1 ? pair : pair.substr(0, index));
			final value:String = index == -1 ? "" : decode(pair.substr(index + 1));
			params.set(key, value);
		}
		return params;
	}

	public static function isOrganic(?result:ReferrerDetails):Bool {
		if (result == null)
			result = details;
		if (result == null || !result.ok)
			return false;
		return result.source == null || result.source == "google-play" && (result.medium == null || result.medium == "organic");
	}

	private static function deliver(result:ReferrerDetails):Void {
		polling = false;
		result = expand(result);
		if (result.ok)
			details = result;

		onResult.dispatch(result);
		final pending:Array<ReferrerDetails->Void> = callbacks;
		callbacks = [];
		for (callback in pending)
			callback(result);
	}

	private static function expand(result:ReferrerDetails):ReferrerDetails {
		if (result == null || !result.ok)
			return result;

		final params:Map<String, String> = parse(result.referrer);
		result.params = params;
		result.source = params.get("utm_source");
		result.medium = params.get("utm_medium");
		result.campaign = params.get("utm_campaign");
		result.content = params.get("utm_content");
		result.term = params.get("utm_term");
		return result;
	}

	private static function decode(value:String):String {
		try {
			return StringTools.urlDecode(StringTools.replace(value, "+", " "));
		} catch (e:Dynamic) {
			return value;
		}
	}

	private static function get_available():Bool
		return invoke("isAvailable", "()Z", [], false);

	private static function get_busy():Bool
		return invoke("isBusy", "()Z", [], false);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
