// Only an explicit affirmative server policy permits new legacy registrations.
export const legacyMutationAllowed = policy => policy?.legacyEnrollmentEnabled === true;
