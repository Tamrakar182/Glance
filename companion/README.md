# Battery companions

Small programs that tell Glance the battery of another device on the same Wi-Fi. Nothing goes through the Internet.

## Mac

Needs macOS 13 or later and the Xcode command-line tools.

```sh
companion/mac/install.sh
```

It builds the helper, starts it at every login and prints a code. In Glance, open Settings → Dashboard → Battery devices → Add a device, choose the Mac and type the code.

- It also reports the Bluetooth accessories whose battery macOS knows, such as headphones, keyboards and mice.
- Code again: `"$HOME/Library/Application Support/Glance Battery/glance-battery" --code`
- Remove everything: `companion/mac/install.sh --remove`

## Protocol

For writing another companion. TCP, port 45654, announced over Bonjour as `_glance-battery._tcp`. One question per connection:

```
GLANCE1 <nonce> <HMAC-SHA256(code, "ask\n" + nonce)>\n
```

The answer is one line of JSON and its signature, then the connection closes:

```
{"batteries":[{"name":"Mac","percent":61,"charging":false}]}\n
<HMAC-SHA256(code, "answer\n" + nonce + "\n" + json)>\n
```

- A battery has a `percent` from 0 to 100, a `level` from 0 (empty) to 4 (full), or neither if it is unknown.
- `"accessory":true` marks the battery of something connected to the device. Glance lists it under the device.
- The nonce is 32 hexadecimal characters, signatures are 64, both in lower case.
- The code is 12 characters from `ABCDEFGHJKLMNPQRSTUVWXYZ23456789`, used as ASCII without separators.
- A wrong signature closes the connection without an answer.
- The code never crosses the network. The reading itself is signed, not encrypted: others on the same Wi-Fi could see a battery level and device name.
