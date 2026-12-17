package com.mauztube.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.mauztube.MainActivity
import com.mauztube.util.tr
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Servizio di sistema per la riproduzione fuori dall'app e a schermo spento.
 * Espone il player di [PlaybackManager] tramite MediaSession: Media3 crea la notifica con i
 * controlli (play/pausa, avanzamento), gestisce cuffie/auto/lockscreen e porta il servizio in
 * foreground mentre si riproduce.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var manager: PlaybackManager

    private var session: MediaSession? = null

    /** Testi della notifica nella lingua dell'app, non in quella del telefono. */
    override fun attachBaseContext(newBase: android.content.Context) {
        com.mauztube.util.I18n.init(newBase)
        super.attachBaseContext(com.mauztube.util.I18n.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, SessionPlayer(manager))
            .setSessionActivity(openApp)
            .setCallback(SkipCallback())
            // Accanto a Precedente / Play / Successivo, come nel player: −10 s e +10 s.
            .setMediaButtonPreferences(
                listOf(
                    skipButton(CommandButton.ICON_SKIP_BACK_10, BACK_10, tr("Back 10 s", "Indietro 10 s"), CommandButton.SLOT_BACK_SECONDARY),
                    skipButton(CommandButton.ICON_SKIP_FORWARD_10, FORWARD_10, tr("Forward 10 s", "Avanti 10 s"), CommandButton.SLOT_FORWARD_SECONDARY),
                )
            )
            .build()
    }

    private fun skipButton(icon: Int, command: SessionCommand, name: String, slot: Int): CommandButton =
        CommandButton.Builder(icon).setSessionCommand(command).setDisplayName(name)
            .setSlots(slot, CommandButton.SLOT_OVERFLOW).build()

    /** Salti di 10 s: dal pannello di Android 13+ arrivano solo come comandi personalizzati. */
    private inner class SkipCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(BACK_10).add(FORWARD_10).build()
                )
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand) {
                BACK_10 -> manager.player.seekBack()
                FORWARD_10 -> manager.player.seekForward()
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    /**
     * Player visto dal sistema (notifica, schermata di blocco, cuffie, auto). Quello vero contiene
     * un solo video alla volta, quindi per Android non esisterebbe un "successivo": qui
     * Precedente e Successivo fanno ciò che fanno i tasti del player (coda, poi consigliati).
     */
    private class SessionPlayer(private val manager: PlaybackManager) : ForwardingSimpleBasePlayer(manager.player) {
        override fun getState(): State {
            val state = super.getState()
            if (state.timeline.isEmpty) return state
            return state.buildUpon()
                .setAvailableCommands(
                    state.availableCommands.buildUpon()
                        .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS)
                        .build()
                )
                .build()
        }

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            when (seekCommand) {
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> manager.playNext()
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> manager.playPrevious()
                else -> return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
            }
            return Futures.immediateVoidFuture()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** App rimossa dai recenti: se non sta suonando non ha senso restare in vita. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        // App chiusa dai recenti: la coda non sopravvive alla chiusura.
        manager.clearQueue()
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            manager.savePosition()
            stopSelf()
        }
    }

    override fun onDestroy() {
        session?.release() // il player appartiene a PlaybackManager e non viene rilasciato qui
        session = null
        super.onDestroy()
    }

    private companion object {
        val BACK_10 = SessionCommand("com.mauztube.BACK_10", Bundle.EMPTY)
        val FORWARD_10 = SessionCommand("com.mauztube.FORWARD_10", Bundle.EMPTY)
    }
}
