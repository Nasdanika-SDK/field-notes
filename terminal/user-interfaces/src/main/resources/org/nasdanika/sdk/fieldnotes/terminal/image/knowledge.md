# A picture from the web

It comes from [docs.nasdanika.org](https://docs.nasdanika.org/images/nasdanika-knowledge.png) each time the demo starts.
Outside of the circle it is transparent, so the terminal can be seen there.

```java
Picture picture = Picture.load(
    "https://docs.nasdanika.org/images/"
        + "nasdanika-knowledge.png");
```

A picture of your own, with a text of your own:

```shell
java -cp user-interfaces.jar \
  org.nasdanika.sdk.fieldnotes.terminal.image.ImageDemo \
  ada.jpg --text ada.md
```
