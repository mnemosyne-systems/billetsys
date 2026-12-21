/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { TranslatedText } from "../i18n/TranslatedText";
import { useTranslation } from "react-i18next";
import type { ChangeEvent, FormEvent } from "react";
import { useEffect, useRef, useState } from "react";
import { useLocation } from "react-router-dom";
import { toast } from "sonner";
import DataState from "../components/common/DataState";
import PageHeader from "../components/layout/PageHeader";
import { UserLogoPreview } from "../components/users/UserProfileSections";
import useJson from "../hooks/useJson";
import type { SessionPageProps } from "../types/app";
import type { ProfileRecord } from "../types/domain";
import { Button } from "../components/ui/button";
import { Input } from "../components/ui/input";
import { PhoneInput } from "../components/ui/aevr/phone-input";
import { CountryDropdown } from "../components/ui/aevr/country-dropdown";
import { Field, FieldLabel } from "../components/ui/field";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "../components/ui/select";
import { countries } from "country-data-list";

interface ProfileFormState {
  name: string;
  email: string;
  fullName: string;
  social: string;
  phoneNumber: string;
  phoneExtension: string;
  countryId: string;
  timezoneId: string;
  companyId: string;
  logoBase64: string;
  preferredLanguage: string;
  emailFormat: string;
  pageSize: string;
  messageSortDirection: string;
}

export default function ProfilePage(props: SessionPageProps) {
  const { t, i18n } = useTranslation();
  void props;
  const location = useLocation();

  const profileState = useJson<ProfileRecord>("/api/profile");
  const profile = profileState.data;
  const [formState, setFormState] = useState<ProfileFormState | null>(null);
  const [saveState, setSaveState] = useState({
    saving: false,
    error: "",
    saved: false,
  });
  const routeError = new URLSearchParams(location.search).get("error") || "";
  const logoInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (profile) {
      setFormState({
        name: profile.username || "",
        email: profile.email || "",
        fullName: profile.fullName || "",
        social: profile.social || "",
        phoneNumber: profile.phoneNumber || "",
        phoneExtension: profile.phoneExtension || "",
        countryId: profile.countryId ? String(profile.countryId) : "",
        timezoneId: profile.timezoneId ? String(profile.timezoneId) : "",
        companyId: profile.currentCompanyId
          ? String(profile.currentCompanyId)
          : "",
        logoBase64: profile.logoBase64 || "",
        preferredLanguage: profile.preferredLanguage || "en",
        emailFormat: profile.emailFormat || "",
        pageSize: profile.pageSize ? String(profile.pageSize) : "10",
        messageSortDirection: profile.messageSortDirection || "desc",
      });
    }
  }, [profile]);

  useEffect(() => {
    if (routeError) {
      toast.error(routeError);
    }
  }, [routeError]);

  const availableTimezones =
    profile?.timezones?.filter(
      (timezone) =>
        !formState?.countryId ||
        String(timezone.countryId) === formState.countryId,
    ) || [];

  const updateField = (field: keyof ProfileFormState, value: string) => {
    setFormState((current) =>
      current ? { ...current, [field]: value } : current,
    );
    setSaveState((current) => ({ ...current, saved: false }));
  };

  const openLogoPicker = () => {
    logoInputRef.current?.click();
  };

  const uploadLogo = (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) {
      return;
    }
    if (!file.type.startsWith("image/")) {
      setSaveState({
        saving: false,
        error: t("Logo must be an image file."),
        saved: false,
      });
      return;
    }
    const reader = new FileReader();
    reader.onload = (loadEvent) => {
      const result = loadEvent.target?.result;
      if (typeof result !== "string") {
        setSaveState({
          saving: false,
          error: t("Unable to read logo file."),
          saved: false,
        });
        return;
      }
      updateField("logoBase64", result);
    };
    reader.onerror = () => {
      setSaveState({
        saving: false,
        error: t("Unable to read logo file."),
        saved: false,
      });
    };
    reader.readAsDataURL(file);
  };

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!formState) {
      return;
    }
    setSaveState({ saving: true, error: "", saved: false });
    try {
      const response = await fetch("/api/profile", {
        method: "POST",
        credentials: "same-origin",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          ...formState,
          name: formState.name,
          countryId: formState.countryId ? Number(formState.countryId) : null,
          timezoneId: formState.timezoneId
            ? Number(formState.timezoneId)
            : null,
          companyId: formState.companyId ? Number(formState.companyId) : null,
          preferredLanguage: formState.preferredLanguage,
          emailFormat: formState.emailFormat || null,
          pageSize: formState.pageSize ? Number(formState.pageSize) : null,
          messageSortDirection: formState.messageSortDirection || null,
        }),
      });
      if (!response.ok) {
        throw new Error(
          (await response.text()) || t("Unable to save profile."),
        );
      }
      const updated = (await response.json()) as ProfileRecord;
      await i18n.changeLanguage(updated.preferredLanguage || "en");
      setFormState((current) =>
        current
          ? {
              ...current,
              name: updated.username || "",
              email: updated.email || "",
              fullName: updated.fullName || "",
              social: updated.social || "",
              phoneNumber: updated.phoneNumber || "",
              phoneExtension: updated.phoneExtension || "",
              countryId: updated.countryId ? String(updated.countryId) : "",
              timezoneId: updated.timezoneId ? String(updated.timezoneId) : "",
              companyId: updated.currentCompanyId
                ? String(updated.currentCompanyId)
                : "",
              logoBase64: updated.logoBase64 || "",
              preferredLanguage: updated.preferredLanguage || "en",
              emailFormat: updated.emailFormat || "",
              pageSize: updated.pageSize ? String(updated.pageSize) : "10",
              messageSortDirection: updated.messageSortDirection || "desc",
            }
          : current,
      );
      setSaveState({ saving: false, error: "", saved: true });
      toast.success(t("Profile saved successfully."));
    } catch (error: unknown) {
      setSaveState({
        saving: false,
        error:
          error instanceof Error ? error.message : t("Unable to save profile."),
        saved: false,
      });
    }
  };

  return (
    <section className="w-full mt-4">
      <PageHeader title={t("Profile")} />

      <DataState state={profileState} emptyMessage={t("Profile unavailable.")}>
        {formState && profile && (
          <form className="space-y-6 pb-20" onSubmit={submit}>
            <div className="grid gap-6 md:grid-cols-2">
              <Field>
                <FieldLabel>
                  {t("Username")} <span className="text-destructive">*</span>
                </FieldLabel>
                <Input
                  value={formState.name}
                  onChange={(event) => updateField("name", event.target.value)}
                  readOnly={Boolean(profile.username)}
                />
              </Field>
              <Field>
                <FieldLabel>{t("Full name")}</FieldLabel>
                <Input
                  value={formState.fullName}
                  onChange={(event) =>
                    updateField("fullName", event.target.value)
                  }
                />
              </Field>
              <Field>
                <FieldLabel>{t("Email")}</FieldLabel>
                <Input
                  type="email"
                  value={formState.email}
                  onChange={(event) => updateField("email", event.target.value)}
                />
              </Field>
              <Field>
                <FieldLabel>{t("Social")}</FieldLabel>
                <Input
                  value={formState.social}
                  onChange={(event) =>
                    updateField("social", event.target.value)
                  }
                />
              </Field>
              <Field>
                <FieldLabel>{t("Phone number")}</FieldLabel>
                <PhoneInput
                  defaultCountry="US"
                  value={formState.phoneNumber}
                  onChange={(value) => updateField("phoneNumber", value || "")}
                />
              </Field>
              <Field>
                <FieldLabel>{t("Phone extension")}</FieldLabel>
                <Input
                  value={formState.phoneExtension}
                  onChange={(event) =>
                    updateField("phoneExtension", event.target.value)
                  }
                />
              </Field>
              <Field>
                <FieldLabel>{t("Country")}</FieldLabel>
                <CountryDropdown
                  defaultValue={
                    countries.all.find(
                      (c) =>
                        c.name ===
                        profile.countries.find(
                          (pc) => String(pc.id) === formState.countryId,
                        )?.name,
                    )?.alpha2 || ""
                  }
                  onChange={(country) => {
                    const matched = profile.countries.find(
                      (c) => c.name === country.name,
                    );
                    const nextCountryId = matched ? String(matched.id) : "";
                    const timezoneStillValid = profile.timezones.some(
                      (timezone) =>
                        String(timezone.id) === formState.timezoneId &&
                        String(timezone.countryId) === nextCountryId,
                    );
                    setFormState((current) =>
                      current
                        ? {
                            ...current,
                            countryId: nextCountryId,
                            timezoneId: timezoneStillValid
                              ? current.timezoneId
                              : "",
                          }
                        : current,
                    );
                    setSaveState((current) => ({
                      ...current,
                      saved: false,
                    }));
                  }}
                />
              </Field>
              <Field>
                <FieldLabel>{t("Time zone")}</FieldLabel>
                <Select
                  value={formState.timezoneId}
                  onValueChange={(value) =>
                    updateField("timezoneId", value === "none" ? "" : value)
                  }
                >
                  <SelectTrigger>
                    <SelectValue placeholder={t("Select a time zone")} />
                  </SelectTrigger>
                  <SelectContent position="popper">
                    <SelectItem value="none">
                      {t("Select a time zone")}
                    </SelectItem>
                    {availableTimezones.map((timezone) => (
                      <SelectItem key={timezone.id} value={String(timezone.id)}>
                        {timezone.name}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </Field>
              <Field>
                <FieldLabel htmlFor="profile-language">
                  {t("Language")}
                </FieldLabel>
                <Select
                  value={formState.preferredLanguage}
                  onValueChange={(value) =>
                    updateField("preferredLanguage", value)
                  }
                >
                  <SelectTrigger id="profile-language">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="en">English</SelectItem>
                    <SelectItem value="de">Deutsch</SelectItem>
                  </SelectContent>
                </Select>
              </Field>
              <Field>
                <FieldLabel>{t("Email format")}</FieldLabel>
                <Select
                  value={formState.emailFormat || "both"}
                  onValueChange={(value) =>
                    updateField("emailFormat", value === "both" ? "" : value)
                  }
                >
                  <SelectTrigger>
                    <SelectValue placeholder={t("Select email format")} />
                  </SelectTrigger>
                  <SelectContent position="popper">
                    <SelectItem value="both">
                      {t("HTML & Plain text")}
                    </SelectItem>
                    <SelectItem value="html">{t("HTML only")}</SelectItem>
                    <SelectItem value="text">{t("Plain text only")}</SelectItem>
                  </SelectContent>
                </Select>
              </Field>
              <Field>
                <FieldLabel>{t("Default rows")}</FieldLabel>
                <Select
                  value={formState.pageSize || "10"}
                  onValueChange={(value) => updateField("pageSize", value)}
                >
                  <SelectTrigger>
                    <SelectValue placeholder={t("Select rows")} />
                  </SelectTrigger>
                  <SelectContent position="popper">
                    <SelectItem value="10">10</SelectItem>
                    <SelectItem value="25">25</SelectItem>
                    <SelectItem value="50">50</SelectItem>
                  </SelectContent>
                </Select>
              </Field>
              <Field>
                <FieldLabel>{t("Default ticket message order")}</FieldLabel>
                <Select
                  value={formState.messageSortDirection || "desc"}
                  onValueChange={(value) =>
                    updateField("messageSortDirection", value)
                  }
                >
                  <SelectTrigger>
                    <SelectValue placeholder={t("Select order")} />
                  </SelectTrigger>
                  <SelectContent position="popper">
                    <SelectItem value="desc">{t("Newest first")}</SelectItem>
                    <SelectItem value="asc">{t("Oldest first")}</SelectItem>
                  </SelectContent>
                </Select>
              </Field>
              {profile.canSelectCompany && (
                <Field>
                  <FieldLabel>{t("Company")}</FieldLabel>
                  <Select
                    value={formState.companyId}
                    onValueChange={(value) =>
                      updateField("companyId", value === "none" ? "" : value)
                    }
                  >
                    <SelectTrigger>
                      <SelectValue placeholder={t("Select a company")} />
                    </SelectTrigger>
                    <SelectContent position="popper">
                      <SelectItem value="none">
                        {t("Select a company")}
                      </SelectItem>
                      {profile.companies.map((company) => (
                        <SelectItem key={company.id} value={String(company.id)}>
                          {company.name}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </Field>
              )}

              <div className="md:col-span-2 pt-4">
                <FieldLabel className="mb-2 block">
                  {t("Profile Logo")}
                </FieldLabel>
                <div className="flex items-center space-x-6">
                  <UserLogoPreview
                    logoBase64={formState.logoBase64}
                    fullName={formState.fullName}
                    username={formState.name}
                    email={formState.email}
                  />
                  <div>
                    <input
                      ref={logoInputRef}
                      type="file"
                      accept="image/*"
                      className="hidden"
                      onChange={uploadLogo}
                    />
                    <Button
                      type="button"
                      variant="outline"
                      onClick={openLogoPicker}
                    >
                      <TranslatedText text="Upload" />
                    </Button>
                  </div>
                </div>
              </div>
            </div>

            <div className="flex items-center justify-end space-x-3 pt-4">
              <Button type="submit" disabled={saveState.saving}>
                {saveState.saving ? t("Saving...") : t("Save")}
              </Button>
            </div>
          </form>
        )}
      </DataState>
    </section>
  );
}
