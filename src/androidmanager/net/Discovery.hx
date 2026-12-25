package androidmanager.net;

import androidmanager.tools.Poller;
#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import lime.app.Event;

typedef NetworkService = {
	var name:String;
	var type:String;

	/**
		The best address to connect to, IPv4 when there is one.
	**/
	var address:String;

	var addresses:Array<String>;
	var port:Int;

	/**
		Whether this is the service that this app announced.
	**/
	var own:Bool;

	/**
		The extra texts the other side announced, such as the name of the room or the version of the game.
	**/
	var attributes:Dynamic<String>;
}

/**
	Finds other devices with the same game on the Wi-Fi network, without knowing their address, using the
	network service discovery of Android (mDNS and DNS-SD). Computers can find and announce the same services
	with Bonjour or Avahi.

	```haxe
	Discovery.register("Room of Ana", "_mygame._tcp", 7777, ["version" => "1.0"]);

	Discovery.onFound.add(service -> trace(service.name, service.address, service.port));
	Discovery.start("_mygame._tcp");
	```
**/
class Discovery {
	static inline final CLASS:String = "androidmanager/NetworkDiscovery";

	/**
		A service was found, or one that was already known changed its address or attributes.
	**/
	public static var onFound(default, null):Event<NetworkService->Void> = new Event<NetworkService->Void>();

	/**
		A service left the network.
	**/
	public static var onLost(default, null):Event<NetworkService->Void> = new Event<NetworkService->Void>();

	/**
		The service of this app is announced. The name can be different, because Android adds a number
		when another device already uses it.
	**/
	public static var onRegistered(default, null):Event<String->Void> = new Event<String->Void>();

	public static var onError(default, null):Event<String->Void> = new Event<String->Void>();

	/**
		The services on the network right now, without the one of this app.
	**/
	public static var services(default, null):Array<NetworkService> = [];

	/**
		The name this app is announced with, empty if it isn't.
	**/
	public static var registeredName(default, null):String = "";

	public static var searching(default, null):Bool = false;

	static var registering:Bool = false;
	static var polling:Bool = false;

	/**
		Announces a service of this app. Replaces the one before.

		@param type The kind of service, such as `_mygame._tcp`. The name has up to 15 letters, numbers and hyphens
		@param attributes Extra texts for whoever finds it. Keep them short, about 200 letters in total
	**/
	public static function register(name:String, type:String, port:Int, ?attributes:Map<String, String>):Bool {
		if (!isValidType(type))
			return false;
		final values:Dynamic = {};
		if (attributes != null)
			for (key => value in attributes)
				Reflect.setField(values, key, value);
		registeredName = "";
		registering = invoke("register", "(Ljava/lang/String;Ljava/lang/String;ILjava/lang/String;)Z", [name, type, port, Json.stringify(values)], false);
		if (registering)
			listen();
		return registering;
	}

	public static function unregister():Void {
		registering = false;
		registeredName = "";
		invoke("unregister", "()V", []);
	}

	/**
		Starts looking for services. Stop it when it is no longer needed, because it uses battery.
	**/
	public static function start(type:String):Bool {
		if (!isValidType(type))
			return false;
		services = [];
		searching = invoke("start", "(Ljava/lang/String;)Z", [type], false);
		if (searching)
			listen();
		return searching;
	}

	public static function stop():Void {
		searching = false;
		services = [];
		invoke("stop", "()V", []);
	}

	public static function isValidType(type:Null<String>):Bool
		return type != null && ~/^_[A-Za-z0-9]([A-Za-z0-9-]{0,13}[A-Za-z0-9])?\._(tcp|udp)\.?$/.match(type);

	static function listen():Void {
		if (polling)
			return;
		polling = true;
		Poller.add(function():Bool {
			if (!searching && !registering) {
				polling = false;
				return true;
			}
			poll();
			return false;
		});
	}

	public static function poll():Void {
		final raw:Null<String> = invoke("pollEvents", "()Ljava/lang/String;", [], "");
		if (raw == null || raw.length == 0)
			return;
		var events:Array<Dynamic> = [];
		try {
			events = Json.parse(raw);
		} catch (e:Dynamic) {
			return;
		}
		for (event in events)
			handle(event);
	}

	static function handle(event:Dynamic):Void {
		switch (event.type : String) {
			case "registered":
				if (registering) {
					registeredName = event.message;
					onRegistered.dispatch(registeredName);
				}
			case "found":
				final service:NetworkService = event.service;
				if (!searching || service.own || (registeredName != "" && service.name == registeredName))
					return;
				remove(service.name);
				services.push(service);
				onFound.dispatch(service);
			case "lost":
				final known:Null<NetworkService> = remove(event.service.name);
				if (searching && known != null)
					onLost.dispatch(known);
			default:
				onError.dispatch(event.message ?? "");
		}
	}

	static function remove(name:String):Null<NetworkService> {
		for (service in services) {
			if (service.name != name)
				continue;
			services.remove(service);
			return service;
		}
		return null;
	}

	static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
