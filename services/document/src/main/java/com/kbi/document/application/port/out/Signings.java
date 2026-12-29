package com.kbi.document.application.port.out;

import com.kbi.document.domain.Signing;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The signings of the terms. */
public interface Signings {
  /** The signing that answers the command. */
  Optional<Signing> answering(UUID applicationId, UUID commandId);

  /** The signing that the operation of integration started, locked until the transaction ends. */
  Optional<Signing> startedBy(UUID operationId);

  /** Records a new signing, unless the command already has one. */
  void add(Signing signing);

  /** Changes the state of the signing. */
  void update(Signing signing);

  /** Signings that the customer confirmed and whose files are not stored yet. */
  List<Signing> confirmed(int limit);

  /** Marks every signing of the application as void. */
  void voidAll(UUID applicationId);
}
