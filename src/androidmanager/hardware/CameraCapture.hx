package androidmanager.hardware;

import androidmanager.tools.PermissionUtils;
import androidmanager.tools.Poller;
#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import haxe.crypto.Base64;
import lime.app.Event;
import lime.graphics.Image;
import lime.graphics.ImageBuffer;
import lime.utils.UInt8Array;

enum abstract CameraFacing(String) from String to String {
	var BACK = "back";
	var FRONT = "front";
	var EXTERNAL = "external";
}

typedef CameraCaptureOptions = {
	@:optional var cameraId:String;
	@:optional var facing:CameraFacing;
	@:optional var width:Int;
	@:optional var height:Int;
	@:optional var mirror:Bool;
	@:optional var rotate:Bool;
	@:optional var photos:Bool;
	@:optional var photoMaxPixels:Int;
}

typedef CameraCaptureInfo = {
	var cameraId:String;
	var front:Bool;
	var width:Int;
	var height:Int;
	var photoWidth:Int;
	var photoHeight:Int;
	var maxZoom:Float;
	var flash:Bool;
}

typedef CameraPhoto = {
	var ok:Bool;
	var path:String;
	var width:Int;
	var height:Int;
	var error:String;
}

class CameraCapture {
	private static inline final CLASS:String = "androidmanager/CameraCapture";

	public static inline final PERMISSION:String = "android.permission.CAMERA";

	public static var onOpen(default, null):Event<CameraCaptureInfo->Void> = new Event<CameraCaptureInfo->Void>();
	public static var onClose(default, null):Event<Void->Void> = new Event<Void->Void>();
	public static var onPhoto(default, null):Event<CameraPhoto->Void> = new Event<CameraPhoto->Void>();
	public static var onError(default, null):Event<String->Void> = new Event<String->Void>();

	public static var supported(get, never):Bool;
	public static var hasPermission(get, never):Bool;
	public static var isOpen(get, never):Bool;
	public static var opening(get, never):Bool;
	public static var frameId(get, never):Float;
	public static var frameWidth(get, never):Int;
	public static var frameHeight(get, never):Int;
	public static var maxZoom(get, never):Float;
	public static var zoom(get, set):Float;
	public static var info(default, null):Null<CameraCaptureInfo> = null;
	public static var lastError(default, null):String = "";

	private static var polling:Bool = false;
	private static var nextPhoto:Int = 0;
	private static var photoCallbacks:Map<Int, CameraPhoto->Void> = [];
	private static var openCallback:Null<(Bool, String) -> Void> = null;
	private static var lastFrame:Float = -1;

	public static function requestPermission(?callback:Bool->Void):Void {
		PermissionUtils.requestPermission(PERMISSION, function(_) {
			if (callback != null)
				callback(hasPermission);
		});
	}

	public static function open(?options:CameraCaptureOptions, ?callback:(Bool, String) -> Void):Void {
		if (options == null)
			options = {};

		if (!hasPermission) {
			requestPermission(function(granted:Bool) {
				if (granted)
					begin(options, callback);
				else
					finishOpen(false, "Permission denied", callback);
			});
			return;
		}

		begin(options, callback);
	}

	private static function begin(options:CameraCaptureOptions, callback:Null<(Bool, String) -> Void>):Void {
		lastFrame = -1;
		if (!invoke("open", "(Ljava/lang/String;)Z", [Json.stringify(options)], false)) {
			poll();
			finishOpen(false, lastError.length > 0 ? lastError : "The camera could not be opened", callback);
			return;
		}

		openCallback = callback;
		watch();
	}

	private static function finishOpen(ok:Bool, error:String, callback:Null<(Bool, String) -> Void>):Void {
		if (!ok) {
			lastError = error;
			onError.dispatch(error);
		}
		if (callback != null)
			callback(ok, error);
	}

	public static function close():Void {
		invoke("close", "()V", []);
		watch();
	}

	public static var newFrame(get, never):Bool;

	public static function readBytes():Null<haxe.io.Bytes> {
		final data:Null<String> = invoke("readFrame", "()Ljava/lang/String;", [], "");
		if (data == null || data.length == 0)
			return null;

		lastFrame = frameId;
		try {
			return Base64.decode(data);
		} catch (e:Dynamic) {
			return null;
		}
	}

	public static function readFrame(?target:Image):Null<Image> {
		final width:Int = frameWidth;
		final height:Int = frameHeight;
		final bytes:Null<haxe.io.Bytes> = readBytes();
		if (bytes == null || width <= 0 || height <= 0 || bytes.length != width * height * 4)
			return null;

		final data:UInt8Array = UInt8Array.fromBytes(bytes);
		if (target != null && target.buffer != null && target.width == width && target.height == height) {
			target.buffer.data = data;
			target.dirty = true;
			target.version++;
			return target;
		}

		final buffer:ImageBuffer = new ImageBuffer(data, width, height);
		buffer.transparent = false;
		return new Image(buffer);
	}

	public static function takePhoto(path:String, quality:Int = 92, ?callback:CameraPhoto->Void):Bool {
		final id:Int = ++nextPhoto;
		if (!invoke("takePhoto", "(ILjava/lang/String;I)Z", [id, path, quality], false))
			return false;

		if (callback != null)
			photoCallbacks.set(id, callback);
		watch();
		return true;
	}

	public static function setTorch(value:Bool):Bool
		return invoke("setTorch", "(Z)Z", [value], false);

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
				case "opened":
					info = event;
					onOpen.dispatch(info);
					final callback = openCallback;
					openCallback = null;
					if (callback != null)
						callback(true, "");
				case "closed":
					info = null;
					onClose.dispatch();
				case "photo":
					final id:Int = event.id;
					final photo:CameraPhoto = {
						ok: event.ok == true,
						path: event.path,
						width: event.width,
						height: event.height,
						error: event.error
					};
					onPhoto.dispatch(photo);
					final callback = photoCallbacks.get(id);
					photoCallbacks.remove(id);
					if (callback != null)
						callback(photo);
				case "error":
					lastError = event.error != null ? event.error : "";
					onError.dispatch(lastError);
					final callback = openCallback;
					openCallback = null;
					if (callback != null)
						callback(false, lastError);
			}
		}
	}

	private static function watch():Void {
		if (polling)
			return;

		polling = true;
		var idle:Int = 0;
		Poller.add(function():Bool {
			poll();
			if (isOpen || opening || Lambda.count(photoCallbacks) > 0) {
				idle = 0;
				return false;
			}
			if (++idle < 30)
				return false;
			polling = false;
			return true;
		});
	}

	private static function get_newFrame():Bool
		return frameId != lastFrame;

	private static function get_supported():Bool
		return invoke("isSupported", "()Z", [], false);

	private static function get_hasPermission():Bool
		return invoke("hasPermission", "()Z", [], false);

	private static function get_isOpen():Bool
		return invoke("isOpen", "()Z", [], false);

	private static function get_opening():Bool
		return invoke("isOpening", "()Z", [], false);

	private static function get_frameId():Float
		return invoke("getFrameId", "()D", [], 0.0);

	private static function get_frameWidth():Int
		return invoke("getFrameWidth", "()I", [], 0);

	private static function get_frameHeight():Int
		return invoke("getFrameHeight", "()I", [], 0);

	private static function get_maxZoom():Float
		return invoke("getMaxZoom", "()F", [], 1.0);

	private static function get_zoom():Float
		return invoke("getZoom", "()F", [], 1.0);

	private static function set_zoom(value:Float):Float {
		invoke("setZoom", "(F)Z", [value], false);
		return value;
	}

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
