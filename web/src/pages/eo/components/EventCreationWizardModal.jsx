import React from 'react';
import { ExternalLink } from 'lucide-react';
import { Link } from 'react-router-dom';
import BaseModal from '../../../components/common/BaseModal';
import AbnormalWageModal from '../../../components/common/AbnormalWageModal';
import {
  EventStepBasicInfo,
  EventStepReview,
  EventStepShifts,
  EventSummarySidebar,
  WizardStepperHeader,
  useEventCreationWizard,
} from '../../../features/event-creation';
import { CREATE_EVENT_GUIDE_ID, getEoGuideUrl } from '../../../features/user-guides';
import './EventCreatePage.css';

/**
 * EventCreationWizardModal - Điều phối quy trình 3 bước tạo sự kiện & ca làm việc.
 * Hỗ trợ chế độ trang workspace (`asPage={true}`) và chế độ Modal (`asPage={false}`).
 */
const EventCreationWizardModal = ({
  isOpen = true,
  asPage = false,
  controlledStep = null,
  draftEventId = '',
  onStepChange,
  onClose,
  onSuccess,
  onEventCreated,
  newEvent,
  setNewEvent,
  skillTaxonomy = [],
}) => {
  const wizard = useEventCreationWizard({
    isOpen,
    controlledStep,
    draftEventId,
    onStepChange,
    onClose,
    onSuccess,
    onEventCreated,
    newEvent,
    setNewEvent,
    skillTaxonomy,
  });

  if (!isOpen) return null;

  if (wizard.restoringDraft) {
    return (
      <div className="page-loading-fallback" style={{ minHeight: '320px' }}>
        <div className="cani-spinner" />
        <span>Đang khôi phục bản nháp sự kiện...</span>
      </div>
    );
  }

  const activeName = wizard.createdEvent?.name || newEvent.name;
  const activeStart = wizard.createdEvent?.startTime || newEvent.startTime;
  const activeEnd = wizard.createdEvent?.endTime || newEvent.endTime;
  const activePoster = newEvent.imageUrl || wizard.createdEvent?.imageUrl;

  const wizardMainContent = (
    <>
      {wizard.currentStep === 1 && (
        <EventStepBasicInfo
          newEvent={newEvent}
          setNewEvent={setNewEvent}
          step1Errors={wizard.step1Errors}
          setStep1Errors={wizard.setStep1Errors}
          uploadingEventImg={wizard.uploadingEventImg}
          onUploadEventImage={wizard.handleEventImageUpload}
          regionInfo={wizard.regionInfo}
          submitting={wizard.submitting}
          hasCreatedEvent={Boolean(wizard.createdEvent)}
          hasMatchingQuota={wizard.hasMatchingQuota}
          subscriptionInfo={wizard.subscriptionInfo}
          loadingSubscription={wizard.loadingSubscription}
          onSelectMode={wizard.handleSelectEventMode}
          onGoToSubscription={wizard.handleGoToSubscription}
          onCancel={wizard.handleRequestCancelWizard}
          onSubmit={wizard.handleStep1Submit}
        />
      )}

      {wizard.currentStep === 2 && (
        <EventStepShifts
          eventName={activeName}
          eventStart={activeStart}
          eventEnd={activeEnd}
          floorInfo={wizard.floorInfo}
          shiftsList={wizard.shiftsList}
          totalWorkers={wizard.totalWorkers}
          totalEstimatedCost={wizard.totalEstimatedCost}
          isAddingShift={wizard.isAddingShift}
          onOpenShiftForm={wizard.openShiftForm}
          editingShiftIndex={wizard.editingShiftIndex}
          hasUnsavedShift={wizard.hasUnsavedShift}
          shiftNavigationPending={wizard.shiftNavigationPending}
          onKeepEditing={wizard.keepEditingShift}
          onResolveNavigation={wizard.resolveShiftNavigation}
          onCloseShiftForm={() => wizard.requestShiftNavigation(wizard.closeShiftForm)}
          shiftErrors={wizard.shiftErrors}
          setShiftErrors={wizard.setShiftErrors}
          currentShift={wizard.currentShift}
          setCurrentShift={wizard.setCurrentShift}
          wageMode={wizard.wageMode}
          onSwitchWageMode={wizard.handleSwitchWageMode}
          shiftPackageWage={wizard.shiftPackageWage}
          setShiftPackageWage={wizard.setShiftPackageWage}
          onPackageWageChange={wizard.handlePackageWageChange}
          currentShiftTotal={wizard.currentShiftTotal}
          riskAnalysis={wizard.riskAnalysis}
          skillTaxonomy={skillTaxonomy}
          skillNameMap={wizard.skillNameMap}
          activeAddress={wizard.activeAddress}
          activeLat={wizard.activeLat}
          activeLng={wizard.activeLng}
          submitting={wizard.submitting}
          onQuickSplit={wizard.handleQuickSplit}
          onStartEditShift={(shift, index) => {
            if (wizard.editingShiftIndex !== index) {
              wizard.requestShiftNavigation(() => wizard.handleStartEditShift(shift, index));
            }
          }}
          onDuplicateShift={(shift) => wizard.requestShiftNavigation(() => wizard.handleDuplicateShift(shift))}
          onDeleteShift={wizard.handleDeleteShift}
          onRoleChange={wizard.handleRoleChange}
          onShiftTimeChange={wizard.handleShiftTimeChange}
          onBenchmarkLoaded={wizard.setCurrentShiftBenchmark}
          onSaveShift={wizard.handleSaveShift}
          onBackToStep1={() => wizard.handleStepNavigation(1)}
          onProceedToStep3={() => wizard.handleStepNavigation(3)}
        />
      )}

      {wizard.currentStep === 3 && (
        <EventStepReview
          eventName={activeName}
          eventMode={wizard.createdEvent?.mode || newEvent.mode}
          posterUrl={activePoster}
          startTime={activeStart}
          endTime={activeEnd}
          activeAddress={wizard.activeAddress}
          regionInfo={wizard.regionInfo}
          shiftsList={wizard.shiftsList}
          totalWorkers={wizard.totalWorkers}
          totalEstimatedCost={wizard.totalEstimatedCost}
          submitting={wizard.submitting}
          hasMatchingQuota={wizard.hasMatchingQuota}
          loadingSubscription={wizard.loadingSubscription}
          subscriptionInfo={wizard.subscriptionInfo}
          onJumpToStep1={() => wizard.setCurrentStep(1)}
          onEditShiftAtStep2={(shift, idx) => {
            wizard.setCurrentStep(2);
            wizard.handleStartEditShift(shift, idx);
          }}
          onBackToStep2={() => wizard.setCurrentStep(2)}
          onSaveAsDraft={wizard.handleSaveAsDraft}
          onActivateMatching={wizard.handleActivateMatching}
          onSwitchToInviteAndPublish={wizard.handleSwitchToInviteAndPublish}
          onGoToSubscription={wizard.handleGoToSubscription}
        />
      )}

      <AbnormalWageModal
        isOpen={Boolean(wizard.abnormalWageWarning)}
        warningData={wizard.abnormalWageWarning}
        loading={wizard.submitting}
        onEditWage={wizard.handleCloseAbnormalWage}
        onConfirmSubmit={wizard.handleConfirmAbnormalWage}
      />
    </>
  );

  if (asPage) {
    return (
      <div className="ecw-page-container">
        <WizardStepperHeader
          title={activeName}
          currentStep={wizard.currentStep}
          hasDraft={Boolean(wizard.createdEvent?.eventId)}
          canJumpToStep={wizard.canJumpToStep}
          onJumpToStep={wizard.handleStepNavigation}
          onCancel={wizard.handleRequestCancelWizard}
          helpLink={(
            <Link
              className="ecw-back-btn"
              to={getEoGuideUrl(CREATE_EVENT_GUIDE_ID)}
              target="_blank"
              rel="noopener"
              aria-label="Xem hướng dẫn tạo sự kiện (mở trong thẻ mới)"
            >
              Xem hướng dẫn <ExternalLink size={15} aria-hidden="true" />
            </Link>
          )}
        />

        <div className={`ecw-workspace-grid ${wizard.currentStep === 1 ? 'is-step1' : ''}`}>
          <div className="ecw-main-card">{wizardMainContent}</div>

          {wizard.currentStep >= 2 && (
            <EventSummarySidebar
              currentStep={wizard.currentStep}
              posterUrl={activePoster}
              eventName={activeName}
              eventMode={wizard.createdEvent?.mode || newEvent.mode}
              startTime={activeStart}
              endTime={activeEnd}
              activeAddress={wizard.activeAddress}
              regionInfo={wizard.regionInfo}
              shiftsList={wizard.shiftsList}
              totalWorkers={wizard.totalWorkers}
              totalEstimatedCost={wizard.totalEstimatedCost}
            />
          )}
        </div>
      </div>
    );
  }

  return (
    <BaseModal
      isOpen={isOpen}
      onClose={wizard.handleClose}
      size="xl"
      tone="brand"
      eyebrow="Quy trình thiết lập sự kiện & ca làm việc"
      title={activeName ? (
        <span className="ecw-truncated-title" title={activeName}>{activeName}</span>
      ) : 'Tạo Sự Kiện & Ca Làm Việc Mới'}
    >
      {wizardMainContent}
    </BaseModal>
  );
};

export default EventCreationWizardModal;
