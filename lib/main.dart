import 'package:flutter/material.dart';
import 'package:workmanager/workmanager.dart';
import 'app.dart';
import 'services/keyboard_hint_service.dart';
import 'services/webdav_service.dart';
import 'state/app_state.dart';

@pragma('vm:entry-point')
void callbackDispatcher() {
  Workmanager().executeTask((task, inputData) async {
    if (task == WebDavService.syncTaskName) {
      final state = AppState();
      await state.init();
      if (state.settings.webDav.autoSync && state.settings.webDav.isConfigured) {
        await state.uploadWebDavBackup();
      }
    }
    return Future.value(true);
  });
}

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  KeyboardHintService.instance.attach();
  try {
    await Workmanager().initialize(callbackDispatcher, isInDebugMode: false);
  } catch (_) {
    // 非 Android 平台跳过 WorkManager 初始化
  }
  final state = AppState();
  await state.init();
  runApp(XiaoxintikuApp(state: state));
}
