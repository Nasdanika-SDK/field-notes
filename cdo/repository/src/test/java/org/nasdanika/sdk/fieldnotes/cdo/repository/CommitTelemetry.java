package org.nasdanika.sdk.fieldnotes.cdo.repository;

import org.eclipse.emf.cdo.server.IRepository;
import org.eclipse.emf.cdo.server.IStoreAccessor;
import org.eclipse.emf.cdo.server.ITransaction;
import org.eclipse.net4j.util.om.monitor.OMMonitor;

import io.opentelemetry.api.trace.Span;

/**
 * Tells the current span which commit it made, so that a revision leads to the trace that made it.
 */
// tag::commit[]
final class CommitTelemetry implements IRepository.WriteAccessHandler {

	@Override
	public void handleTransactionBeforeCommitting(
			ITransaction transaction, IStoreAccessor.CommitContext commit, OMMonitor monitor) {}

	@Override
	public void handleTransactionAfterCommitted(
			ITransaction transaction, IStoreAccessor.CommitContext commit, OMMonitor monitor) {
		Span.current() // <1>
			.setAttribute("cdo.repository", transaction.getRepository().getName())
			.setAttribute("cdo.branch", commit.getBranchPoint().getBranch().getPathName())
			.setAttribute("cdo.commit.timestamp", commit.getBranchPoint().getTimeStamp()) // <2>
			.setAttribute("cdo.commit.new", commit.getNewObjects().length)
			.setAttribute("cdo.commit.changed", commit.getDirtyObjectDeltas().length)
			.setAttribute("cdo.commit.detached", commit.getDetachedObjects().length);
	}

}
// end::commit[]
