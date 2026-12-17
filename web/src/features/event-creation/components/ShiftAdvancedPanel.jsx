import React, { useId, useRef, useState } from 'react';
import { ChevronDown, ChevronRight, Trash2, UploadCloud } from 'lucide-react';
import { eoService } from '../../../services/eoService';
import { showToast } from '../../../components/common/Toast';
import ShiftSkillSelector from '../../../pages/eo/components/ShiftSkillSelector';
import { DEFAULT_SHIFT_RECRUITMENT_RADIUS_KM, resolveShiftRecruitmentRadius } from '../../../utils/shiftRecruitmentRadius';

/**
 * ShiftAdvancedPanel - Khối tùy chọn bổ sung (Kỹ năng yêu cầu, Trang phục, Bán kính & Ảnh ca).
 * Phần Đầu việc & Minh chứng đã được đưa trực tiếp ra ngoài biểu mẫu chính để dễ thao tác.
 */
export default function ShiftAdvancedPanel({
  shiftData,
  setShiftData,
  skillTaxonomy = [],
  defaultOpen = false,
  showMinReliabilityScore = false,
  showShiftImageUpload = true,
  lockTimeAndMoney = false,
}) {
  const [isOpen, setIsOpen] = useState(defaultOpen);
  const [activeTab, setActiveTab] = useState('SKILLS');
  const [uploadingImg, setUploadingImg] = useState(false);
  const shiftFileInputRef = useRef(null);
  const radiusInputId = useId();

  const selectedSkillsCount =
    Array.isArray(shiftData.skillRequirements) && shiftData.skillRequirements.length > 0
      ? shiftData.skillRequirements.length
      : Array.isArray(shiftData.requiredSkills)
        ? shiftData.requiredSkills.length
        : 0;

  const handleImageUpload = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      showToast('Vui lòng chọn định dạng file ảnh (JPG, PNG, WEBP, GIF)', 'error');
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      showToast('Dung lượng ảnh không được vượt quá 5MB', 'error');
      return;
    }
    setUploadingImg(true);
    try {
      const res = await eoService.uploadImage(file);
      const url = res.url || res;
      setShiftData((prev) => ({ ...prev, imageUrl: url }));
      showToast('Tải ảnh minh họa ca làm việc thành công!', 'success');
    } catch (err) {
      showToast('Lỗi khi tải ảnh: ' + (err.response?.data?.message || err.message), 'error');
    } finally {
      setUploadingImg(false);
      if (shiftFileInputRef.current) shiftFileInputRef.current.value = '';
    }
  };

  return (
    <div className="ecw-advanced-panel">
      <button
        type="button"
        className="ecw-advanced-toggle"
        aria-expanded={isOpen}
        onClick={() => setIsOpen((prev) => !prev)}
      >
        <span className="ecw-advanced-title">
          {isOpen ? <ChevronDown size={16} aria-hidden="true" /> : <ChevronRight size={16} aria-hidden="true" />}
          <span>Tùy chọn bổ sung: Kỹ năng, Trang phục &amp; Ảnh ca</span>
        </span>
      </button>

      {isOpen && (
        <div className="ecw-advanced-body">
          <div className="ecw-adv-tabs" role="tablist" aria-label="Các mục tùy chọn nâng cao">
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'SKILLS'}
              className={`ecw-adv-tab-btn ${activeTab === 'SKILLS' ? 'is-active' : ''}`}
              onClick={() => setActiveTab('SKILLS')}
            >
              Kỹ năng yêu cầu ({selectedSkillsCount})
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'EXTRAS'}
              className={`ecw-adv-tab-btn ${activeTab === 'EXTRAS' ? 'is-active' : ''}`}
              onClick={() => setActiveTab('EXTRAS')}
            >
              Trang phục, Bán kính &amp; Ảnh ca
            </button>
          </div>

          {activeTab === 'SKILLS' && (
            <ShiftSkillSelector
              jobType={shiftData.jobType}
              selectedSkillIds={shiftData.requiredSkills}
              onChange={(nextSkills) => setShiftData((prev) => ({ ...prev, requiredSkills: nextSkills }))}
              performedSkillId={shiftData.performedSkillId}
              onPerformedSkillChange={(nextId) => setShiftData((prev) => ({ ...prev, performedSkillId: nextId }))}
              skillRequirements={shiftData.skillRequirements}
              onSkillRequirementsChange={(nextReqs) => setShiftData((prev) => ({ ...prev, skillRequirements: nextReqs }))}
              customSkillNotes={shiftData.customSkillNotes}
              onCustomSkillNotesChange={(nextNotes) => setShiftData((prev) => ({ ...prev, customSkillNotes: nextNotes }))}
              taxonomy={skillTaxonomy}
            />
          )}

          {activeTab === 'EXTRAS' && (
            <div className="ecw-extras-stack">
              <div className="eo-form-row ecw-no-mb">
                <div className="eo-form-group ecw-no-mb">
                  <label>Trang Phục Yêu Cầu</label>
                  <input
                    type="text"
                    className="eo-form-input"
                    placeholder="Ví dụ: Áo sơ mi trắng, quần tây đen"
                    value={shiftData.dressCode || ''}
                    onChange={(e) => setShiftData((prev) => ({ ...prev, dressCode: e.target.value }))}
                  />
                </div>
                {showMinReliabilityScore ? (
                  <div className="eo-form-group ecw-no-mb">
                    <label>Điểm uy tín tối thiểu</label>
                    <input
                      type="number"
                      min="0"
                      max="100"
                      disabled={lockTimeAndMoney}
                      className="eo-form-input"
                      value={shiftData.minReliabilityScore ?? 60}
                      onChange={(e) => setShiftData((prev) => ({ ...prev, minReliabilityScore: e.target.value }))}
                    />
                  </div>
                ) : (
                  <div className="eo-form-group ecw-no-mb">
                    <label htmlFor={radiusInputId}>Bán kính tìm nhân sự (km)</label>
                    <input
                      id={radiusInputId}
                      type="number"
                      min="1"
                      max="50"
                      className="eo-form-input"
                      value={shiftData.maxDistanceKm ?? ''}
                      onFocus={(e) => e.target.select()}
                      onChange={(e) => {
                        const raw = e.target.value.replace(/^0+(?=\d)/, '');
                        if (raw === '') {
                          setShiftData((prev) => ({ ...prev, maxDistanceKm: '' }));
                          return;
                        }
                        setShiftData((prev) => ({
                          ...prev,
                          maxDistanceKm: Math.max(1, Math.min(50, parseFloat(raw) || DEFAULT_SHIFT_RECRUITMENT_RADIUS_KM)),
                        }));
                      }}
                      onBlur={() => {
                        setShiftData((prev) => ({
                          ...prev,
                          maxDistanceKm: resolveShiftRecruitmentRadius(prev.maxDistanceKm),
                        }));
                      }}
                    />
                  </div>
                )}
              </div>

              {showShiftImageUpload && (
                <div className="eo-form-group ecw-no-mb">
                  <div className="ecw-field-label-row">
                    <span>Ảnh Minh Họa Ca Làm / Đồng Phục (Tùy chọn)</span>
                    <span className="ecw-field-hint">JPG, PNG, WEBP, GIF • Max 5MB</span>
                  </div>
                  <input
                    type="file"
                    ref={shiftFileInputRef}
                    accept="image/*"
                    style={{ display: 'none' }}
                    onChange={handleImageUpload}
                  />
                  {!shiftData.imageUrl ? (
                    <button
                      type="button"
                      disabled={uploadingImg}
                      onClick={() => shiftFileInputRef.current?.click()}
                      className="ecw-upload-dropzone is-compact"
                    >
                      <UploadCloud size={17} aria-hidden="true" />
                      <span className="ecw-upload-title">
                        {uploadingImg ? 'Đang tải ảnh lên...' : 'Tải ảnh minh họa ca làm'}
                      </span>
                    </button>
                  ) : (
                    <div className="ecw-poster-preview">
                      <img
                        src={shiftData.imageUrl}
                        alt="Ảnh minh họa ca làm"
                        className="ecw-shift-img-preview"
                        onError={(e) => (e.target.style.display = 'none')}
                      />
                      <div className="ecw-poster-bar">
                        <span className="ecw-poster-status">Đã tải ảnh minh họa ca làm việc</span>
                        <div className="ecw-poster-actions">
                          <button
                            type="button"
                            disabled={uploadingImg}
                            onClick={() => shiftFileInputRef.current?.click()}
                            className="ecw-text-btn is-primary"
                          >
                            {uploadingImg ? 'Đang tải...' : 'Đổi ảnh'}
                          </button>
                          <button
                            type="button"
                            onClick={() => setShiftData((prev) => ({ ...prev, imageUrl: '' }))}
                            className="ecw-text-btn is-danger"
                          >
                            <Trash2 size={13} aria-hidden="true" /> Gỡ ảnh
                          </button>
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              )}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
