# OpenEnding BLE

Unity 6000.3 이상, Android 8.0(API 26) 이상

## 설치

Package Manager > `+` > Install package from git URL

```
https://github.com/oeccsy/OpenEnding-AndroidPlugin.git?path=/UnityPackage#main
```

## 설치 후 꼭 할 것: 코루틴 의존성

AAR은 자기 의존성을 넘기지 않는다. 빠뜨리면 실행 중 멈춘다.

1. Project Settings > Player > Android > Publishing Settings > **Custom Main Gradle Template** 체크
2. `Assets/Plugins/Android/mainTemplate.gradle`의 `dependencies`에 추가

```gradle
implementation 'org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2'
```

## BleLab

`Tools/BleLab/BleLab.unity`. TextMesh Pro Essential Resources가 프로젝트에 있어야 한다.
