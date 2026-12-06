package androidmanager.view;

#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import lime.app.Event;

typedef DisplayInfo = {
	var id:Int;
	var name:String;
	var isDefault:Bool;
	var valid:Bool;
	var rotation:Int;
	var refreshRate:Float;
	var refreshRates:Array<Float>;
	var presentation:Bool;
	var secure:Bool;
	var state:Int;
	var width:Int;
	var height:Int;
	var density:Float;
	var dpi:Int;
	var xdpi:Float;
	var ydpi:Float;
	var hdr:Array<String>;
	var maxLuminance:Float;
	var wideColorGamut:Bool;
	var hdrSdrRatio:Float;
}

class Displays {
	private static inline final CLASS:String = "androidmanager/Displays";

	public static var onAdded(default, null):Event<DisplayInfo->Void> = new Event<DisplayInfo->Void>();
	public static var onRemoved(default, null):Event<Int->Void> = new Event<Int->Void>();
	public static var onChanged(default, null):Event<DisplayInfo->Void> = new Event<DisplayInfo->Void>();

	public static var listening(default, null):Bool = false;
	public static var count(get, never):Int;
	public static var external(get, never):Bool;
	public static var presentationCount(get, never):Int;
	public static var primary(get, never):Null<DisplayInfo>;

	public static function list():Array<DisplayInfo> {
		var raw:Null<String> = invoke("getDisplays", "()Ljava/lang/String;", [], "[]");
		var result:Array<DisplayInfo> = [];
		try {
			var parsed:Array<Dynamic> = Json.parse(raw != null && raw != "" ? raw : "[]");
			for (entry in parsed)
				result.push(parse(entry));
		} catch (e:Dynamic) {}
		return result;
	}

	public static function get(id:Int):Null<DisplayInfo> {
		var raw:Null<String> = invoke("getDisplay", "(I)Ljava/lang/String;", [id], "");
		if (raw == null || raw == "")
			return null;
		try {
			return parse(Json.parse(raw));
		} catch (e:Dynamic) {
			return null;
		}
	}

	public static function supportsHdr(?display:DisplayInfo):Bool {
		var target:Null<DisplayInfo> = display != null ? display : primary;
		return target != null && target.hdr.length > 0;
	}

	public static function maxRefreshRate(?display:DisplayInfo):Float {
		var target:Null<DisplayInfo> = display != null ? display : primary;
		if (target == null)
			return 60;
		var best:Float = target.refreshRate;
		for (rate in target.refreshRates)
			if (rate > best)
				best = rate;
		return best;
	}

	public static function describe(display:DisplayInfo):String {
		var parts:Array<String> = ['#${display.id} ${display.name}', '${display.width}x${display.height}', '${Math.round(display.refreshRate)}Hz', '${display.dpi}dpi'];
		if (display.hdr.length > 0)
			parts.push('HDR ' + display.hdr.join("/"));
		if (display.wideColorGamut)
			parts.push("wide color");
		if (display.presentation)
			parts.push("presentation");
		return parts.join(", ");
	}

	public static function startListening():Void {
		if (listening)
			return;
		listening = true;
		#if android
		JNICache.call(CLASS, "startListening", "(Lorg/haxe/lime/HaxeObject;)V", [new DisplayHandler()]);
		#end
	}

	public static function stopListening():Void {
		if (!listening)
			return;
		listening = false;
		invoke("stopListening", "()V", []);
	}

	@:noCompletion
	public static function __added(id:Int):Void {
		var info:Null<DisplayInfo> = get(id);
		if (info != null)
			onAdded.dispatch(info);
	}

	@:noCompletion
	public static function __changed(id:Int):Void {
		var info:Null<DisplayInfo> = get(id);
		if (info != null)
			onChanged.dispatch(info);
	}

	static function parse(entry:Dynamic):DisplayInfo {
		var rates:Array<Float> = [];
		var rawRates:Null<Array<Dynamic>> = entry.refreshRates;
		if (rawRates != null)
			for (rate in rawRates)
				rates.push(Std.parseFloat(Std.string(rate)));
		var hdr:Array<String> = [];
		var rawHdr:Null<Array<Dynamic>> = entry.hdr;
		if (rawHdr != null)
			for (type in rawHdr)
				hdr.push(Std.string(type));
		return {
			id: toInt(entry.id),
			name: entry.name != null ? Std.string(entry.name) : "",
			isDefault: entry.isDefault == true || Reflect.field(entry, "default") == true,
			valid: entry.valid != false,
			rotation: toInt(entry.rotation),
			refreshRate: toFloat(entry.refreshRate, 60),
			refreshRates: rates,
			presentation: entry.presentation == true,
			secure: entry.secure == true,
			state: toInt(entry.state),
			width: toInt(entry.width),
			height: toInt(entry.height),
			density: toFloat(entry.density, 1),
			dpi: toInt(entry.dpi),
			xdpi: toFloat(entry.xdpi, 0),
			ydpi: toFloat(entry.ydpi, 0),
			hdr: hdr,
			maxLuminance: toFloat(entry.maxLuminance, 0),
			wideColorGamut: entry.wideColorGamut == true,
			hdrSdrRatio: toFloat(entry.hdrSdrRatio, 1)
		};
	}

	static function toInt(value:Dynamic):Int {
		if (value == null)
			return 0;
		var parsed:Null<Int> = Std.parseInt(Std.string(value));
		return parsed != null ? parsed : 0;
	}

	static function toFloat(value:Dynamic, fallback:Float):Float {
		if (value == null)
			return fallback;
		var parsed:Float = Std.parseFloat(Std.string(value));
		return Math.isNaN(parsed) ? fallback : parsed;
	}

	private static function get_count():Int
		return list().length;

	private static function get_external():Bool {
		for (display in list())
			if (!display.isDefault && display.valid)
				return true;
		return false;
	}

	private static function get_presentationCount():Int
		return invoke("getPresentationCount", "()I", [], 0);

	private static function get_primary():Null<DisplayInfo> {
		for (display in list())
			if (display.isDefault)
				return display;
		return null;
	}

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}

#if android
@:noCompletion
private class DisplayHandler #if (lime >= "8.0.0") implements lime.system.JNI.JNISafety #end {
	public function new() {}

	@:keep
	#if (lime >= "8.0.0") @:runOnMainThread #end
	public function onDisplayAdded(id:Int):Void {
		Displays.__added(id);
	}

	@:keep
	#if (lime >= "8.0.0") @:runOnMainThread #end
	public function onDisplayRemoved(id:Int):Void {
		Displays.onRemoved.dispatch(id);
	}

	@:keep
	#if (lime >= "8.0.0") @:runOnMainThread #end
	public function onDisplayChanged(id:Int):Void {
		Displays.__changed(id);
	}
}
#end
