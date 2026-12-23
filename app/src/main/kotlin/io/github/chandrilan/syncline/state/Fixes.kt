package io.github.chandrilan.syncline.state

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason

/** What the user can do about a problem. */
enum class Fix {
    Preview, LookAtFiles,

    /** Merges both sides again, so that files missing on one side come back. */
    BringBack,

    /** Lets the next run delete as much as it wanted to. */
    AllowDeletes,

    /** The same for a run that wanted to change everything. */
    GoOn,
    MergeAgain, Retry, Edit, Login, AllowAccess, MakeRoom, Log, Report,
}

/** Every problem comes with a way out. The first one is what most people want, and never the one that deletes. */
fun fixes(reason: Reason, direction: Direction): List<Fix> {
    val twoWay = direction == Direction.TwoWay
    return when (reason) {
        Reason.NeedsPreview -> listOf(Fix.Preview)
        Reason.TooManyDeletes -> listOfNotNull(Fix.LookAtFiles, Fix.BringBack.takeIf { twoWay }, Fix.AllowDeletes, Fix.Edit.takeIf { !twoWay })
        Reason.FolderEmpty -> if (twoWay) listOf(Fix.BringBack, Fix.AllowDeletes, Fix.Retry) else listOf(Fix.Retry, Fix.AllowDeletes, Fix.Edit)
        Reason.EverythingChanged -> listOf(Fix.LookAtFiles, Fix.GoOn, Fix.Edit)
        Reason.BaselineUnusable -> listOf(Fix.MergeAgain, Fix.Report)
        Reason.SidesDiffer -> listOfNotNull(Fix.MergeAgain.takeIf { twoWay }, Fix.Retry, Fix.Log, Fix.Report)
        Reason.LoginRejected -> listOf(Fix.Login, Fix.Retry)
        Reason.ServerChanged -> listOf(Fix.Login, Fix.Log)
        Reason.NoStorageAccess -> listOf(Fix.AllowAccess)
        Reason.FolderMissing, Reason.FolderUnreadable -> listOf(Fix.Retry, Fix.Edit)
        Reason.NotAFolder, Reason.FolderReadOnly, Reason.FoldersOverlap, Reason.PathsTooLong, Reason.ChangeTimeRejected -> listOf(Fix.Edit)
        // The files are named in the run. Only the user can do something about them.
        Reason.NameTooLong, Reason.FileTooLarge, Reason.FileAndFolder -> listOf(Fix.LookAtFiles, Fix.Retry)
        Reason.PermissionDenied -> listOf(Fix.Retry, Fix.Edit)
        Reason.LocalStorageFull -> listOf(Fix.MakeRoom, Fix.Retry)
        Reason.RemoteStorageFull -> listOf(Fix.Retry)
        Reason.RcloneNotStarted -> listOf(Fix.Retry, Fix.Report)
        Reason.Other -> listOf(Fix.Retry, Fix.Log, Fix.Report)
        Reason.AlreadyRunning, Reason.Locked, Reason.Network, Reason.TooManyRequests, Reason.ChangedMeanwhile -> listOf(Fix.Retry)
    }
}
