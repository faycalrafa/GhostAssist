# User Request — Ghost Companion UX Overhaul, Phonon TTS, Voice Actions & Circle-to-Search

## Verbatim Request

before starting split this project into many slices don't miss any of my intentions you can even ask me for fruther details if something is not clear and write the plan and specs in details .

 make it not in the center but a little bit above that so it doens't cover the text area , the make it's display box bigger so animation like the embrella fits and when he does boo it doesn't show an egly square ,  make it so that when the user moves it in typing mode it rememebers that postion and goes back there when in typing mode , no need to say prompt for porompt , and when it gets a cmd it shows it above it (the compoanion) ,, remove the in app companion , and invite the user to turn on on first boot , or it should be on by default invite the user to fill out the permission on first boot, read how the readaloud phonon companion app of bookreader works and integrate it with this app as well for tts , add sound effect when it does boo! there should be thunder sound , whe user press anywhere other than the poup it should auto close the popup , if possible add another moode , when user is typing or is focused on an input  the ghost should bring out  a kyeboard and start typing as well when it's just in the input the ghost brings out his keyboard , if user is typing it start typing as well , add another one , when user is calling or in a call it should pick up it's phone as well , when user long press the ghost it start a listenning for voice action , add a programable voice action , page where user can set some keywords that would trigger action ,  like call brother would call a specific contact , the user should be able to say something keyword that would trigger and automation, cloud be even sending a mail , openning an app , searching in chrome , when doing cercle to search it should take a screen shot of that area and send it to google or google lens , when user pick search web else it is added to the context of ghost and user can say what he wants anwsers about direclty with his voice the replay if the companion phonon app is set , should be readaloud if not text is shown , but if it is set , you don't show any text on the screen it just reply aloud , so form that popup remove ask ghost and run icm factory , 

check the bug when tucked and user reactivate system overlay it doesn't come up untill the user force kill the app , also add it permanont notification when tucked it's only temporary user can tap that notification ghost comes back

some error logs for you :
=== GhostAssist Diagnostic Logs ===
App Version: 1.0.0
Device: Google Pixel 5 (Android 14, API 34)
Memory Usage: 15MB / 512MB
Export Time: 2026-12-25 16:42:27
Total Entries: 212
------------------------------------

[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt__Builders_commonKt.launch$default(Builders.common.kt:200)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt.launch$default(dex-id-52b4320051ff75653f8c2ef7c7433012fd158672-30149:1)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.internal.ChannelFlowTransformLatest$flowCollect$3$1.emit(Merge.kt:29)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.StateFlowImpl.collect(StateFlow.kt:401)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.StateFlowImpl$collect$1.invokeSuspend(StateFlow.kt:15)
[11:52:20.666] D/SavedLog: 	at kotlin.coroutines.jvm.internal.BaseContinuationImpl.resumeWith(ContinuationImpl.kt:34)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.DispatchedTask.run(DispatchedTask.kt:100)
[11:52:20.666] D/SavedLog: 	at android.os.Handler.handleCallback(Handler.java:958)
[11:52:20.666] D/SavedLog: 	at android.os.Handler.dispatchMessage(Handler.java:99)
[11:52:20.666] D/SavedLog: 	at android.os.Looper.loopOnce(Looper.java:205)
[11:52:20.666] D/SavedLog: 	at android.os.Looper.loop(Looper.java:294)
[11:52:20.666] D/SavedLog: 	at android.app.ActivityThread.main(ActivityThread.java:8177)
[11:52:20.666] D/SavedLog: 	at java.lang.reflect.Method.invoke(Native Method)
[11:52:20.666] D/SavedLog: 	at com.android.internal.os.RuntimeInit$MethodAndArgsCaller.run(RuntimeInit.java:552)
[11:52:20.666] D/SavedLog: 	at com.android.internal.os.ZygoteInit.main(ZygoteInit.java:971)
[11:52:20.666] E/SavedLog: [11:49:42.820] E/ServiceLifecycleOwner: Failed transitioning overlay lifecycle to CREATED: Restarter must be created only during owner's initialization stage
[11:52:20.666] D/SavedLog: java.lang.IllegalStateException: Restarter must be created only during owner's initialization stage
[11:52:20.666] D/SavedLog: 	at androidx.savedstate.internal.SavedStateRegistryImpl.performAttach(SavedStateRegistryImpl.kt:89)
[11:52:20.666] D/SavedLog: 	at androidx.savedstate.SavedStateRegistryController.performAttach(SavedStateRegistryController.android.kt:28)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.ServiceLifecycleOwner.onCreate(ServiceLifecycleOwner.kt:50)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.ServiceLifecycleOwner.onResume(ServiceLifecycleOwner.kt:69)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostOverlayWindowManager.attach(GhostOverlayWindowManager.kt:113)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostOverlayWindowManager.applySettings(GhostOverlayWindowManager.kt:144)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostAccessibilityService$onServiceConnected$2$1.invokeSuspend(GhostAccessibilityService.kt:87)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostAccessibilityService$onServiceConnected$2$1.invoke(GhostAccessibilityService.kt:8)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostAccessibilityService$onServiceConnected$2$1.invoke(GhostAccessibilityService.kt:4)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.FlowKt__MergeKt$mapLatest$1.invokeSuspend(Merge.kt:213)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.FlowKt__MergeKt$mapLatest$1.invoke(Merge.kt:13)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.FlowKt__MergeKt$mapLatest$1.invoke(Merge.kt:4)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.internal.ChannelFlowTransformLatest$flowCollect$3$1$2.invokeSuspend(Merge.kt:30)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.internal.ChannelFlowTransformLatest$flowCollect$3$1$2.invoke(Merge.kt:8)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.internal.ChannelFlowTransformLatest$flowCollect$3$1$2.invoke(Merge.kt:4)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.intrinsics.UndispatchedKt.startCoroutineUndispatched(Undispatched.kt:20)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.CoroutineStart.invoke(CoroutineStart.kt:360)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.AbstractCoroutine.start(AbstractCoroutine.kt:134)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt__Builders_commonKt.launch(Builders.common.kt:209)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt.launch(dex-id-52b4320051ff75653f8c2ef7c7433012fd158672-30149:1)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt__Builders_commonKt.launch$default(Builders.common.kt:200)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt.launch$default(dex-id-52b4320051ff75653f8c2ef7c7433012fd158672-30149:1)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.internal.ChannelFlowTransformLatest$flowCollect$3$1.emit(Merge.kt:29)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.StateFlowImpl.collect(StateFlow.kt:401)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.StateFlowImpl$collect$1.invokeSuspend(StateFlow.kt:15)
[11:52:20.666] D/SavedLog: 	at kotlin.coroutines.jvm.internal.BaseContinuationImpl.resumeWith(ContinuationImpl.kt:34)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.DispatchedTask.run(DispatchedTask.kt:100)
[11:52:20.666] D/SavedLog: 	at android.os.Handler.handleCallback(Handler.java:958)
[11:52:20.666] D/SavedLog: 	at android.os.Handler.dispatchMessage(Handler.java:99)
[11:52:20.666] D/SavedLog: 	at android.os.Looper.loopOnce(Looper.java:205)
[11:52:20.666] D/SavedLog: 	at android.os.Looper.loop(Looper.java:294)
[11:52:20.666] D/SavedLog: 	at android.app.ActivityThread.main(ActivityThread.java:8177)
[11:52:20.666] D/SavedLog: 	at java.lang.reflect.Method.invoke(Native Method)
[11:52:20.666] D/SavedLog: 	at com.android.internal.os.RuntimeInit$MethodAndArgsCaller.run(RuntimeInit.java:552)
[11:52:20.666] D/SavedLog: 	at com.android.internal.os.ZygoteInit.main(ZygoteInit.java:971)
[11:52:20.666] E/SavedLog: [11:49:42.820] E/ServiceLifecycleOwner: Failed transitioning overlay lifecycle to RESUMED: State is 'DESTROYED' and cannot be moved to `RESUMED` in component com.ghostassist.app.companion.overlay.ServiceLifecycleOwner@51e2b8e
[11:52:20.666] D/SavedLog: java.lang.IllegalStateException: State is 'DESTROYED' and cannot be moved to `RESUMED` in component com.ghostassist.app.companion.overlay.ServiceLifecycleOwner@51e2b8e
[11:52:20.666] D/SavedLog: 	at androidx.lifecycle.LifecycleRegistryKt.checkLifecycleStateTransition(LifecycleRegistry.kt:96)
[11:52:20.666] D/SavedLog: 	at androidx.lifecycle.LifecycleRegistry.moveToState(LifecycleRegistry.jvm.kt:127)
[11:52:20.666] D/SavedLog: 	at androidx.lifecycle.LifecycleRegistry.setCurrentState(LifecycleRegistry.jvm.kt:102)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.ServiceLifecycleOwner.onResume(ServiceLifecycleOwner.kt:71)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostOverlayWindowManager.attach(GhostOverlayWindowManager.kt:113)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostOverlayWindowManager.applySettings(GhostOverlayWindowManager.kt:144)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostAccessibilityService$onServiceConnected$2$1.invokeSuspend(GhostAccessibilityService.kt:87)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostAccessibilityService$onServiceConnected$2$1.invoke(GhostAccessibilityService.kt:8)
[11:52:20.666] D/SavedLog: 	at com.ghostassist.app.companion.overlay.GhostAccessibilityService$onServiceConnected$2$1.invoke(GhostAccessibilityService.kt:4)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.FlowKt__MergeKt$mapLatest$1.invokeSuspend(Merge.kt:213)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.FlowKt__MergeKt$mapLatest$1.invoke(Merge.kt:13)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.FlowKt__MergeKt$mapLatest$1.invoke(Merge.kt:4)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.internal.ChannelFlowTransformLatest$flowCollect$3$1$2.invokeSuspend(Merge.kt:30)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.internal.ChannelFlowTransformLatest$flowCollect$3$1$2.invoke(Merge.kt:8)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.internal.ChannelFlowTransformLatest$flowCollect$3$1$2.invoke(Merge.kt:4)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.intrinsics.UndispatchedKt.startCoroutineUndispatched(Undispatched.kt:20)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.CoroutineStart.invoke(CoroutineStart.kt:360)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.AbstractCoroutine.start(AbstractCoroutine.kt:134)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt__Builders_commonKt.launch(Builders.common.kt:209)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt.launch(dex-id-52b4320051ff75653f8c2ef7c7433012fd158672-30148:1)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt__Builders_commonKt.launch$default(Builders.common.kt:200)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.BuildersKt.launch$default(dex-id-52b4320051ff75653f8c2ef7c7433012fd158672-30149:1)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.internal.ChannelFlowTransformLatest$flowCollect$3$1.emit(Merge.kt:29)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.StateFlowImpl.collect(StateFlow.kt:401)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.flow.StateFlowImpl$collect$1.invokeSuspend(StateFlow.kt:15)
[11:52:20.666] D/SavedLog: 	at kotlin.coroutines.jvm.internal.BaseContinuationImpl.resumeWith(ContinuationImpl.kt:34)
[11:52:20.666] D/SavedLog: 	at kotlinx.coroutines.DispatchedTask.run(DispatchedTask.kt:100)
[11:52:20.666] D/SavedLog: 	at android.os.Handler.handleCallback(Handler.java:958)
[11:52:20.666] D/SavedLog: 	at android.os.Handler.dispatchMessage(Handler.java:99)
[11:52:20.666] D/SavedLog: 	at android.os.Looper.loopOnce(Looper.java:205)
[11:52:20.666] D/SavedLog: 	at android.os.Looper.loop(Looper.java:294)
[11:52:20.666] D/SavedLog: 	at android.app.ActivityThread.main(ActivityThread.java:8177)
[11:52:20.666] D/SavedLog: 	at java.lang.reflect.Method.invoke(Native Method)
[11:52:20.666] D/SavedLog: 	at com.android.internal.os.RuntimeInit$MethodAndArgsCaller.run(RuntimeInit.java:552)
[11:52:20.666] D/SavedLog: 	at com.android.internal.os.ZygoteInit.main(ZygoteInit.java:971)
[11:52:20.666] I/SavedLog: [11:49:42.826] I/GhostOverlayWinMgr: Ghost overlay attached
[11:52:20.666] E/SavedLog: [11:51:23.544] E/InAppGhostLayer: In-app ghost animation loop stopped: The coroutine scope left the composition
[11:52:20.666] D/SavedLog: androidx.compose.runtime.LeftCompositionCancellationException: The coroutine scope left the composition
[11:52:20.666] E/SavedLog: [11:51:24.060] E/InAppGhostLayer: In-app ghost animation loop stopped: The coroutine scope left the composition
[11:52:20.666] D/SavedLog: androidx.compose.runtime.LeftCompositionCancellationException: The coroutine scope left the composition
[11:52:20.666] I/SavedLog: [11:52:00.069] I/PermissionUtils: Opened overlay permission settings
[11:52:20.666] I/AppLogger: Persistent disk logger initialized: /data/user/0/com.ghostassist.app/files/logs/app_logs.log
[11:52:20.667] I/GhostCrashHandler: GhostCrashHandler installed as default UncaughtExceptionHandler.
[11:52:20.669] I/GhostAssistApp: GhostAssist application initialized
[11:52:31.098] I/GhostOverlayWinMgr: Ghost overlay attached
[11:52:31.099] I/GhostAccessibility: GhostAccessibilityService connected
[12:23:41.613] I/GhostOverlayWinMgr: Ghost overlay detached
[12:23:41.628] E/InAppGhostLayer: In-app ghost animation loop stopped: The coroutine scope left the composition
androidx.compose.runtime.LeftCompositionCancellationException: The coroutine scope left the composition

[13:31:29.245] I/GhostOverlayWinMgr: Ghost overlay detached
[13:31:30.764] I/GhostOverlayWinMgr: Ghost overlay detached
[13:31:30.764] I/GhostAccessibility: GhostAccessibilityService connected
[13:31:38.123] I/PermissionUtils: Opened overlay permission settings
[13:31:41.690] I/PermissionUtils: Opened overlay permission settings
[13:31:54.712] I/GhostOverlayWinMgr: Ghost overlay attached
[14:09:50.263] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Created fresh isolated session id=kbd-reply-1-b7363669 owner=overlay purpose=kbd-reply priority=INTERACTIVE forceNoThinking=true
[14:09:50.269] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-1-b7363669] Waiting for inference gate (priority=INTERACTIVE, queued=1)
[14:09:50.269] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-1-b7363669] Inference lock acquired after 0ms (priority=INTERACTIVE)
[14:09:50.272] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Cloud config updated: url=https://api.mistral.ai/v1, model=codestral-2508, ready=true
[14:09:50.274] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Starting stateless Cloud stream inference: model=codestral-2508 endpoint=https://api.mistral.ai/v1/chat/completions
[14:09:50.953] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-1-b7363669] Released inference lock after 684ms
[14:09:50.953] I/ScreenSummarizeCoord: [DefaultDispatcher-worker-1] Fresh session kbd-reply-1-b7363669 completed in 703ms (len=5)
[14:09:50.955] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Disposed isolated session id=kbd-reply-1-b7363669 owner=overlay
[14:10:02.066] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Created fresh isolated session id=kbd-reply-2-b333aa17 owner=overlay purpose=kbd-reply priority=INTERACTIVE forceNoThinking=true
[14:10:02.066] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-2-b333aa17] Waiting for inference gate (priority=INTERACTIVE, queued=1)
[14:10:02.066] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-2-b333aa17] Inference lock acquired after 0ms (priority=INTERACTIVE)
[14:10:02.066] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Cloud config updated: url=https://api.mistral.ai/v1, model=codestral-2508, ready=true
[14:10:02.067] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Starting stateless Cloud stream inference: model=codestral-2508 endpoint=https://api.mistral.ai/v1/chat/completions
[14:10:02.679] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-2-b333aa17] Released inference lock after 613ms
[14:10:02.679] I/ScreenSummarizeCoord: [DefaultDispatcher-worker-1] Fresh session kbd-reply-2-b333aa17 completed in 614ms (len=35)
[14:10:02.679] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Disposed isolated session id=kbd-reply-2-b333aa17 owner=overlay
[15:48:31.405] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Created fresh isolated session id=kbd-reply-3-12256b07 owner=overlay purpose=kbd-reply priority=INTERACTIVE forceNoThinking=true
[15:48:31.405] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-3-12256b07] Waiting for inference gate (priority=INTERACTIVE, queued=1)
[15:48:31.405] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-3-12256b07] Inference lock acquired after 0ms (priority=INTERACTIVE)
[15:48:31.409] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Cloud config updated: url=https://api.mistral.ai/v1, model=codestral-2508, ready=true
[15:48:31.411] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Starting stateless Cloud stream inference: model=codestral-2508 endpoint=https://api.mistral.ai/v1/chat/completions
[15:48:33.815] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-3-12256b07] Released inference lock after 2410ms
[15:48:33.815] I/ScreenSummarizeCoord: [DefaultDispatcher-worker-1] Fresh session kbd-reply-3-12256b07 completed in 2421ms (len=1246)
[15:48:33.815] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Disposed isolated session id=kbd-reply-3-12256b07 owner=overlay
[15:49:01.990] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Created fresh isolated session id=kbd-fix-4-b95ee48d owner=overlay purpose=kbd-fix priority=INTERACTIVE forceNoThinking=true
[15:49:01.990] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-fix:overlay:kbd-fix-4-b95ee48d] Waiting for inference gate (priority=INTERACTIVE, queued=1)
[15:49:01.990] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-fix:overlay:kbd-fix-4-b95ee48d] Inference lock acquired after 0ms (priority=INTERACTIVE)
[15:49:01.991] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Cloud config updated: url=https://api.mistral.ai/v1, model=codestral-2508, ready=true
[15:49:01.991] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Starting stateless Cloud stream inference: model=codestral-2508 endpoint=https://api.mistral.ai/v1/chat/completions
[15:49:02.319] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-fix:overlay:kbd-fix-4-b95ee48d] Released inference lock after 329ms
[15:49:02.320] I/ScreenSummarizeCoord: [DefaultDispatcher-worker-1] Fresh session kbd-fix-4-b95ee48d completed in 330ms (len=26)
[15:49:02.320] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Disposed isolated session id=kbd-fix-4-b95ee48d owner=overlay
[15:49:23.376] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Created fresh isolated session id=kbd-cmd-5-af2789e3 owner=overlay purpose=kbd-cmd priority=INTERACTIVE forceNoThinking=true
[15:49:23.376] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-cmd:overlay:kbd-cmd-5-af2789e3] Waiting for inference gate (priority=INTERACTIVE, queued=1)
[15:49:23.376] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-cmd:overlay:kbd-cmd-5-af2789e3] Inference lock acquired after 0ms (priority=INTERACTIVE)
[15:49:23.376] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Cloud config updated: url=https://api.mistral.ai/v1, model=codestral-2508, ready=true
[15:49:23.377] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Starting stateless Cloud stream inference: model=codestral-2508 endpoint=https://api.mistral.ai/v1/chat/completions
[15:49:23.830] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-cmd:overlay:kbd-cmd-5-af2789e3] Released inference lock after 454ms
[15:49:23.830] I/ScreenSummarizeCoord: [DefaultDispatcher-worker-1] Fresh session kbd-cmd-5-af2789e3 completed in 455ms (len=22)
[15:49:23.830] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Disposed isolated session id=kbd-cmd-5-af2789e3 owner=overlay
[15:49:52.828] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Created fresh isolated session id=kbd-reply-6-87974240 owner=overlay purpose=kbd-reply priority=INTERACTIVE forceNoThinking=true
[15:49:52.828] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-6-87974240] Waiting for inference gate (priority=INTERACTIVE, queued=1)
[15:49:52.828] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-6-87974240] Inference lock acquired after 0ms (priority=INTERACTIVE)
[15:49:52.829] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Cloud config updated: url=https://api.mistral.ai/v1, model=codestral-2508, ready=true
[15:49:52.829] I/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Starting stateless Cloud stream inference: model=codestral-2508 endpoint=https://api.mistral.ai/v1/chat/completions
[15:49:53.019] E/OpenAiCloudEngine: [DefaultDispatcher-worker-1] Cloud API request failed (429): {"object":"error","message":"Rate limit exceeded","type":"rate_limited","param":null,"code":"1300","raw_status_code":429}
[15:49:53.019] D/GpuInferenceGate: [DefaultDispatcher-worker-1] [kbd-reply:overlay:kbd-reply-6-87974240] Released inference lock after 191ms
[15:49:53.019] I/ScreenSummarizeCoord: [DefaultDispatcher-worker-1] Fresh session kbd-reply-6-87974240 completed in 192ms (len=134)
[15:49:53.020] D/LlmSessionFactory: [DefaultDispatcher-worker-1] Disposed isolated session id=kbd-reply-6-87974240 owner=overlay
[15:50:27.812] D/LlmSessionFactor

## Clarifications confirmed by user

- **A1 (Long-press in typing mode):** Long-press Ghost starts voice listening in normal mode; keep long-press for quick `:cmd` strip in typing mode.
- **A2 (Phonon silent read-aloud scope):** All Ghost replies (Circle-to-Search Q&A, voice Q&A, and Summarize Screen) speak aloud with no text popup when Phonon is set; tapping Ghost while speaking stops audio.
- **A3 (Voice action call & email behavior):** Direct call (`ACTION_CALL` with optional `CALL_PHONE` permission, falling back to `ACTION_DIAL`) and pre-filled email composer (`ACTION_SENDTO` `mailto:` with recipient/subject/body).
- **A4 (Circle-to-Search post-lasso flow):** Show compact buttons after circling: `Search Web (Google Lens)`, `Ask Ghost (Voice)`, `Copy`, and `Cancel` — tapping `Ask Ghost (Voice)` closes the overlay, attaches the crop + text to Ghost, and immediately starts voice listening.
